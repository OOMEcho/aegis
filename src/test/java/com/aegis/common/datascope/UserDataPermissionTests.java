package com.aegis.common.datascope;

import com.aegis.common.exception.BusinessException;
import com.aegis.config.security.customize.TokenService;
import com.aegis.modules.dept.mapper.DeptMapper;
import com.aegis.modules.permission.mapper.PermissionMapper;
import com.aegis.modules.role.domain.dto.UserAndRoleQueryDTO;
import com.aegis.modules.role.domain.entity.Role;
import com.aegis.modules.role.mapper.RoleMapper;
import com.aegis.modules.user.domain.dto.UserDTO;
import com.aegis.modules.user.domain.entity.User;
import com.aegis.modules.user.mapper.UserMapper;
import com.aegis.modules.user.mapper.UserRoleMapper;
import com.aegis.modules.user.service.UserConvert;
import com.aegis.modules.user.service.UserDataAccess;
import com.aegis.modules.user.service.impl.UserServiceImpl;
import com.aegis.utils.SecurityUtils;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.SqlCommandType;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 用户管理数据范围、角色变更及 SQL 拦截回归测试
 */
class UserDataPermissionTests {

    private final UserMapper userMapper = mock(UserMapper.class);
    private final DeptMapper deptMapper = mock(DeptMapper.class);
    private final RoleMapper roleMapper = mock(RoleMapper.class);
    private final UserRoleMapper userRoleMapper = mock(UserRoleMapper.class);
    private final PermissionMapper permissionMapper = mock(PermissionMapper.class);
    private final DataPermissionHandler handler = new DataPermissionHandler(deptMapper, roleMapper);
    private final UserDataAccess access = new UserDataAccess(userMapper, roleMapper, deptMapper, permissionMapper);

    @BeforeAll
    static void initializeMapperMetadata() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "user-data-permission-test");
        assistant.setCurrentNamespace(UserMapper.class.getName());
        TableInfoHelper.initTableInfo(assistant, User.class);
    }

    @AfterEach
    void clearContexts() {
        DataPermissionContextHolder.clear();
    }

    @Test
    void combinesCustomDepartmentsDescendantsAndOwnRecord() {
        when(roleMapper.getEnabledUserRoles(7L)).thenReturn(List.of(role(1L, "2"), role(2L, "4"), role(3L, "5")));
        when(roleMapper.getCustomDeptIds(7L)).thenReturn(Set.of(20L));
        when(deptMapper.getDeptAndChildrenIds(10L)).thenReturn(Set.of(10L, 11L));
        try (var security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(activeUser(7L, 10L));
            var scope = handler.getCurrentUserDataPermission();
            assertThat(scope.getDeptIds()).containsExactlyInAnyOrder(10L, 11L, 20L);
            assertThat(scope.isSelf()).isTrue();
            assertThat(scope.isAll()).isFalse();
        }
    }

    @Test
    void honorsAllDataEvenAlongsideRestrictedRoles() {
        when(roleMapper.getEnabledUserRoles(7L)).thenReturn(List.of(role(1L, "1"), role(2L, "2")));
        try (var security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(activeUser(7L, 10L));
            var scope = handler.getCurrentUserDataPermission();
            assertThat(scope.isAll()).isTrue();
            assertThat(access.query(scope).getSqlSegment()).isEmpty();
            verify(roleMapper, never()).getCustomDeptIds(any());
        }
    }

    @Test
    void emptyScopeProducesAnEmptyQueryAndCannotAuthorizeADepartment() {
        try (var security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(activeUser(7L, null));
            when(roleMapper.getEnabledUserRoles(7L)).thenReturn(List.of(role(1L, "2"), role(2L, "4")));
            when(roleMapper.getCustomDeptIds(7L)).thenReturn(Set.of());
            var scope = handler.getCurrentUserDataPermission();
            assertThat(access.query(scope).getSqlSegment()).contains("1 = 0");
            assertThatThrownBy(() -> access.checkDepartment(20L, scope)).isInstanceOf(BusinessException.class);
            verifyNoInteractions(deptMapper);
        }
    }

    @Test
    void ownRecordScopeAndDepartmentScopeAreGroupedBeforeOtherFilters() {
        var scope = departmentScope();
        scope.setSelf(true);
        var query = access.query(scope).eq(User::getUsername, "sample");
        assertThat(query.getSqlSegment()).containsPattern(
                "\\(\\(dept_id IN \\(.*?\\) OR id = .*?\\) AND username = .*?\\)");
        assertThat(query.getParamNameValuePairs().values()).containsExactlyInAnyOrder(7L, 10L, "sample");
    }

    @Test
    void refusesOutOfScopeDetailsAndWritesBeforeChangingRows() {
        var scopeHandler = mock(DataPermissionHandler.class);
        when(scopeHandler.getCurrentUserDataPermission()).thenReturn(departmentScope());
        var service = service(scopeHandler);
        when(userMapper.selectOne(any())).thenAnswer(call -> {
            var query = call.<com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<User>>getArgument(0);
            assertThat(query.getSqlSegment()).contains("dept_id IN", "AND id =");
            return null;
        });
        assertThatThrownBy(() -> service.detail(30L)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.delete(30L)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(userRoleMapper);
        verify(userMapper, never()).deleteById(any(java.io.Serializable.class));
    }

    @Test
    void allowsInScopeStatusChangeButRefusesTransferOutsideScope() {
        var scopeHandler = mock(DataPermissionHandler.class);
        when(scopeHandler.getCurrentUserDataPermission()).thenReturn(departmentScope());
        var user = activeUser(8L, 10L);
        when(userMapper.selectOne(any())).thenReturn(user);
        var service = service(scopeHandler);

        service.updateStatus(8L);
        assertThat(user.getStatus()).isEqualTo("1");
        verify(userMapper).updateById(user);

        var payload = new UserDTO();
        payload.setId(8L);
        payload.setDeptId(20L);
        assertThatThrownBy(() -> service.update(payload)).isInstanceOf(BusinessException.class);
        verify(userMapper, times(1)).updateById(any(User.class));
    }

    @Test
    void roleGrantRequiresItsOwnPermissionAndAnEnabledRoleTheActorHolds() {
        var scope = departmentScope();
        assertThatThrownBy(() -> access.checkRoleChanges(scope, Set.of(3L), Set.of()))
                .isInstanceOf(BusinessException.class);

        when(permissionMapper.selectPermCodesByUserId(7L)).thenReturn(List.of("system:role:selectAll"));
        when(roleMapper.getEnabledUserRoles(7L)).thenReturn(List.of(role(3L, "3")));
        access.checkRoleChanges(scope, Set.of(3L), Set.of());
        assertThatThrownBy(() -> access.checkRoleChanges(scope, Set.of(4L), Set.of()))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void sensitiveOperationRejectsTargetWithAdditionalPermissions() {
        when(permissionMapper.selectPermCodesByUserId(8L)).thenReturn(List.of("system:role:update"));
        when(permissionMapper.selectPermCodesByUserId(7L)).thenReturn(List.of("system:user:resetPwd"));
        assertThatThrownBy(() -> access.checkSensitiveTarget(activeUser(8L, 10L), departmentScope()))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void genericInterceptorProducesAValidGroupedDepartmentPredicate() throws Exception {
        var scope = departmentScope();
        scope.setSelf(true);
        DataPermission annotation = ScopedMapper.class.getAnnotation(DataPermission.class);
        DataPermissionContextHolder.set(scope, annotation);

        var config = new MybatisConfiguration();
        var sql = "SELECT u.id FROM t_user u WHERE u.status = '0'";
        var statement = new MappedStatement.Builder(config, "scoped.select",
                parameter -> new BoundSql(config, sql, List.of(), parameter), SqlCommandType.SELECT).build();
        BoundSql bound = statement.getBoundSql(null);
        new DataPermissionInterceptor().beforeQuery(null, statement, null, null, null, bound);
        assertThat(bound.getSql()).contains("AND (u.dept_id IN (10) OR u.id = 7)");
        CCJSqlParserUtil.parse(bound.getSql());
    }

    @Test
    void targetFailureDoesNotExecuteTheTargetTwice() throws Throwable {
        var scopeHandler = mock(DataPermissionHandler.class);
        when(scopeHandler.getCurrentUserDataPermission()).thenReturn(departmentScope());
        var target = mock(ProceedingJoinPoint.class);
        var failure = new IllegalStateException("query failed");
        when(target.proceed()).thenThrow(failure);
        DataPermission annotation = ScopedMapper.class.getAnnotation(DataPermission.class);
        assertThatThrownBy(() -> new DataPermissionAspect(scopeHandler).applyDataPermission(target, annotation))
                .isSameAs(failure);
        verify(target).proceed();
        assertThat(DataPermissionContextHolder.get()).isNull();
    }

    @Test
    void roleMemberListsUseScopedSqlForBothAssignedAndUnassignedUsers() throws Exception {
        var config = new MybatisConfiguration();
        String resource = "com/aegis/modules/role/mapper/RoleMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
            new XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse();
        }
        var scope = departmentScope();
        scope.setSelf(true);
        var dto = new UserAndRoleQueryDTO();
        dto.setRoleId(5L);
        for (String list : List.of("allocatedList", "unallocatedList")) {
            var mapper = config.getMappedStatement(RoleMapper.class.getName() + "." + list);
            var sql = mapper.getBoundSql(Map.of("scope", scope, "dto", dto)).getSql();
            assertThat(sql.replaceAll("\\s+", " ")).containsPattern("AND \\( u.dept_id IN \\( \\? \\) OR u.id = \\? \\)");
            CCJSqlParserUtil.parse(sql);
        }
        var enabledRoles = config.getMappedStatement(RoleMapper.class.getName() + ".getEnabledUserRoles");
        var custom = config.getMappedStatement(RoleMapper.class.getName() + ".getCustomDeptIds");
        assertThat(enabledRoles.getBoundSql(Map.of("userId", 7L)).getSql()).contains("r.status = '0'");
        assertThat(custom.getBoundSql(Map.of("userId", 7L)).getSql()).contains("r.status = '0'");
    }

    private UserServiceImpl service(DataPermissionHandler scopeHandler) {
        return new UserServiceImpl(userMapper, deptMapper, userRoleMapper, mock(UserConvert.class),
                mock(TokenService.class), scopeHandler, access);
    }

    private static DataPermissionContext departmentScope() {
        var scope = new DataPermissionContext();
        scope.setUserId(7L);
        scope.setDeptIds(Set.of(10L));
        return scope;
    }

    private static User activeUser(Long id, Long deptId) {
        var user = new User();
        user.setId(id);
        user.setDeptId(deptId);
        user.setStatus("0");
        return user;
    }

    private static Role role(Long id, String scope) {
        var role = new Role();
        role.setId(id);
        role.setRoleCode("role-" + id);
        role.setDataScope(scope);
        return role;
    }

    @DataPermission(tableAlias = "u", userField = "id")
    private static class ScopedMapper {
    }
}
