package com.aegis.common.datascope;

import java.util.stream.Collectors;
import com.aegis.common.constant.DataScopeConstants;
import com.aegis.common.exception.BusinessException;
import com.aegis.common.result.ResultCodeEnum;
import com.baomidou.mybatisplus.core.toolkit.PluginUtils;
import com.baomidou.mybatisplus.extension.plugins.inner.InnerInterceptor;
import lombok.extern.slf4j.Slf4j;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.FromItem;
import net.sf.jsqlparser.statement.select.PlainSelect;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.SqlCommandType;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Set;

/**
 * 数据权限拦截器
 *
 * @author xuesong.lei
 * @since 2025-09-10
 */
@Slf4j
public class DataPermissionInterceptor implements InnerInterceptor {

    @Override
    public void beforeQuery(Executor executor, MappedStatement ms, Object parameter, RowBounds rowBounds, ResultHandler resultHandler, BoundSql boundSql) {
        if (!SqlCommandType.SELECT.equals(ms.getSqlCommandType())) {
            return;
        }

        // 从线程本地变量获取数据权限信息
        DataPermissionContextHolder.DataPermissionInfo permissionInfo = DataPermissionContextHolder.get();
        if (permissionInfo == null) {// 没有权限信息，说明方法没有添加@DataPermission注解，直接放行
            return;
        }

        DataPermission dataPermission = permissionInfo.getAnnotation();
        DataPermissionContext context = permissionInfo.getContext();
        // 注解未启用或拥有全部数据权限时，保留原查询条件
        if (!dataPermission.enable() || context.isAll()) {
            return;
        }

        try {
            // 解析查询 SQL，无法应用权限条件时终止查询
            Statement statement = CCJSqlParserUtil.parse(boundSql.getSql());
            if (!(statement instanceof PlainSelect)) {
                throw new BusinessException(ResultCodeEnum.LACK_OF_AUTHORITY);
            }
            PlainSelect select = (PlainSelect) statement;
            Expression filter = buildDataPermissionExpression(select, dataPermission, context);
            // 将原有条件与数据范围分别加括号，保留各自的 AND、OR 优先级
            Expression where = select.getWhere();
            select.setWhere(where == null ? filter : new AndExpression(
                    new ParenthesedExpressionList<>(where), new ParenthesedExpressionList<>(filter)));
            // 替换 SQL，供后续分页拦截器生成总数和分页查询
            PluginUtils.mpBoundSql(boundSql).sql(select.toString());
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("无法应用数据权限，Mapper: {}", ms.getId(), e);
            throw new BusinessException(ResultCodeEnum.LACK_OF_AUTHORITY);
        }
    }

    /**
     * 构建数据权限 SQL 条件，合并部门范围和本人范围
     *
     * @param select 查询语句
     * @param annotation 数据权限注解
     * @param context 当前用户的数据权限上下文
     * @return 数据权限过滤条件
     */
    private Expression buildDataPermissionExpression(PlainSelect select, DataPermission annotation,
                                                     DataPermissionContext context) {
        String table = getMainTableAlias(select, annotation);
        Expression departments = context.getDeptIds().isEmpty() ? null
                : buildInExpression(table, getDeptField(annotation), context.getDeptIds());
        if (context.isSelf()) {
            Expression self = new EqualsTo(buildColumn(table, getUserField(annotation)),
                    new LongValue(context.getUserId()));
            return departments == null ? self : new OrExpression(departments, self);
        }
        // 没有授权部门且没有本人权限时，使用恒假条件返回空结果
        return departments == null ? new EqualsTo(new LongValue(1), new LongValue(0)) : departments;
    }

    /**
     * 获取主表别名，如果注解指定则优先使用
     */
    private String getMainTableAlias(PlainSelect plainSelect, DataPermission dataPermission) {
        if (dataPermission != null && StringUtils.hasText(dataPermission.tableAlias())) {
            return dataPermission.tableAlias();
        }

        FromItem fromItem = plainSelect.getFromItem();
        if (fromItem instanceof Table) {
            Table table = (Table) fromItem;
            return table.getAlias() != null ? table.getAlias().getName() : table.getName();
        }

        throw new BusinessException(ResultCodeEnum.LACK_OF_AUTHORITY);
    }

    /**
     * 获取部门字段，优先使用注解指定的字段
     */
    private String getDeptField(DataPermission dataPermission) {
        return (dataPermission != null && StringUtils.hasText(dataPermission.deptField()))
                ? dataPermission.deptField()
                : DataScopeConstants.DEFAULT_DEPT_FIELD;
    }

    /**
     * 获取用户字段，优先使用注解指定的字段
     */
    private String getUserField(DataPermission dataPermission) {
        return (dataPermission != null && StringUtils.hasText(dataPermission.userField()))
                ? dataPermission.userField()
                : DataScopeConstants.DEFAULT_USER_FIELD;
    }

    /**
     * 构建 IN 条件
     */
    private Expression buildInExpression(String tablePrefix, String field, Set<Long> values) {
        InExpression in = new InExpression();
        in.setLeftExpression(buildColumn(tablePrefix, field));

        List<LongValue> list = values.stream().map(LongValue::new).collect(Collectors.toList());
        in.setRightExpression(new ParenthesedExpressionList<>(list));
        return in;
    }

    /**
     * 使用 Column 避免 SQL 注入
     */
    private Column buildColumn(String tablePrefix, String field) {
        if (StringUtils.hasText(tablePrefix)) {
            return new Column(tablePrefix + "." + field);
        }
        return new Column(field);
    }
}
