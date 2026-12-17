package com.aegis.common.datascope;

import com.aegis.common.exception.BusinessException;
import com.aegis.config.security.customize.TokenService;
import com.aegis.modules.dept.mapper.DeptMapper;
import com.aegis.modules.permission.mapper.PermissionMapper;
import com.aegis.modules.role.domain.dto.UserAndRoleQueryDTO;
import com.aegis.modules.role.domain.entity.Role;
import com.aegis.modules.role.mapper.RoleMapper;
import com.aegis.modules.role.service.impl.RoleServiceImpl;
import com.aegis.modules.user.domain.dto.UserDTO;
import com.aegis.modules.user.domain.entity.User;
import com.aegis.modules.user.mapper.UserMapper;
import com.aegis.modules.user.mapper.UserRoleMapper;
import com.aegis.modules.user.service.UserConvert;
import com.aegis.modules.user.service.UserDataAccess;
import com.aegis.modules.user.service.impl.UserServiceImpl;
import com.aegis.utils.SecurityUtils;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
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
import org.mockito.MockedStatic;

import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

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
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "user-data-permission-test");
        assistant.setCurrentNamespace(UserMapper.class.getName());
        TableInfoHelper.initTableInfo(assistant, User.class);
    }

    @AfterEach
    void clearContexts() {
        DataPermissionContextHolder.clear();
    }

    @Test
    void revokeOnlyCanRemoveHeldRoleWithoutGrantingOrListingRoles() {
        DataPermissionContext scope = departmentScope();
        List<Role> bound = Arrays.asList(role(3L, "3"), role(4L, "3"));
        when(roleMapper.getEnabledUserRoles(7L)).thenReturn(Collections.singletonList(bound.get(0)));
        when(permissionMapper.selectPermCodesByUserId(7L)).thenReturn(Collections.singletonList("system:role:cancel"));
        assertThat(access.revocableRoleIds(scope, bound)).containsExactly(3L);
        access.checkRoleChanges(scope, Collections.emptySet(), Collections.singleton(3L));
        assertThatThrownBy(() -> access.checkRoleChanges(scope, Collections.singleton(3L), Collections.emptySet()))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> access.checkRoleChanges(scope, Collections.emptySet(), Collections.singleton(4L)))
                .isInstanceOf(BusinessException.class);
        when(permissionMapper.selectPermCodesByUserId(7L)).thenReturn(Collections.singletonList("system:role:selectAll"));
        assertThat(access.revocableRoleIds(scope, bound)).isEmpty();
    }

    @Test
    void combinesCustomDepartmentsDescendantsAndOwnRecord() {
        when(roleMapper.getEnabledUserRoles(7L)).thenReturn(Arrays.asList(role(1L, "2"), role(2L, "4"), role(3L, "5")));
        when(roleMapper.getCustomDeptIds(7L)).thenReturn(Collections.singleton(20L));
        when(deptMapper.getDeptAndChildrenIds(10L)).thenReturn(new HashSet<>(Arrays.asList(10L, 11L)));
        try (MockedStatic<SecurityUtils> security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(activeUser(7L, 10L));
            DataPermissionContext scope = handler.getCurrentUserDataPermission();
            assertThat(scope.getDeptIds()).containsExactlyInAnyOrder(10L, 11L, 20L);
            assertThat(scope.isSelf()).isTrue();
            assertThat(scope.isAll()).isFalse();
        }
    }

    @Test
    void honorsAllDataEvenAlongsideRestrictedRoles() {
        when(roleMapper.getEnabledUserRoles(7L)).thenReturn(Arrays.asList(role(1L, "1"), role(2L, "2")));
        try (MockedStatic<SecurityUtils> security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(activeUser(7L, 10L));
            DataPermissionContext scope = handler.getCurrentUserDataPermission();
            assertThat(scope.isAll()).isTrue();
            assertThat(access.query(scope).getSqlSegment()).isEmpty();
            verify(roleMapper, never()).getCustomDeptIds(any());
        }
    }

    @Test
    void emptyScopeProducesAnEmptyQueryAndCannotAuthorizeADepartment() {
        try (MockedStatic<SecurityUtils> security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(activeUser(7L, null));
            when(roleMapper.getEnabledUserRoles(7L)).thenReturn(Arrays.asList(role(1L, "2"), role(2L, "4")));
            when(roleMapper.getCustomDeptIds(7L)).thenReturn(Collections.emptySet());
            DataPermissionContext scope = handler.getCurrentUserDataPermission();
            assertThat(access.query(scope).getSqlSegment()).contains("1 = 0");
            assertThatThrownBy(() -> access.checkDepartment(20L, scope)).isInstanceOf(BusinessException.class);
            verifyNoInteractions(deptMapper);
        }
    }

    @Test
    void ownRecordScopeAndDepartmentScopeAreGroupedBeforeOtherFilters() {
        DataPermissionContext scope = departmentScope();
        scope.setSelf(true);
        LambdaQueryWrapper<User> query = access.query(scope).eq(User::getUsername, "sample");
        assertThat(query.getSqlSegment()).containsPattern(
                "\\(\\(dept_id IN \\(.*?\\) OR id = .*?\\) AND username = .*?\\)");
        assertThat(query.getParamNameValuePairs().values()).containsExactlyInAnyOrder(7L, 10L, "sample");
    }

    @Test
    void refusesOutOfScopeDetailsAndWritesBeforeChangingRows() {
        DataPermissionHandler scopeHandler = mock(DataPermissionHandler.class);
        when(scopeHandler.getCurrentUserDataPermission()).thenReturn(departmentScope());
        UserServiceImpl service = service(scopeHandler);
        when(userMapper.selectOne(any())).thenAnswer(call -> {
            LambdaQueryWrapper<User> query = call.getArgument(0);
            assertThat(query.getSqlSegment()).contains("dept_id IN", "AND id =");
            return null;
        });
        assertThatThrownBy(() -> service.detail(30L)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.delete(30L)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(userRoleMapper);
        verify(userMapper, never()).retireUser(any(), any());
    }

    @Test
    void roleStatusChecksVersionAndNeverTogglesAnAlreadyDisabledRole() {
        RoleServiceImpl service = new RoleServiceImpl(roleMapper, null, null, null, null, null, handler, access);
        Role role = role(3L, "3");
        role.setStatus("1");
        role.setVersion(2);
        when(roleMapper.selectById(3L)).thenReturn(role);
        assertThatThrownBy(() -> service.updateStatus(3L, "1", 1))
                .isInstanceOf(BusinessException.class).hasMessageContaining("刷新");
        service.updateStatus(3L, "1", 2);
        verify(roleMapper, never()).updateById(any(Role.class));
        when(roleMapper.updateById(role)).thenReturn(1);
        service.updateStatus(3L, "0", 2);
        assertThat(role.getStatus()).isEqualTo("0");
        verify(roleMapper).updateById(role);
    }

    @Test
    void staleStatusChangeIsNotReportedAsSuccessful() {
        DataPermissionHandler scopeHandler = mock(DataPermissionHandler.class);
        when(scopeHandler.getCurrentUserDataPermission()).thenReturn(departmentScope());
        User user = activeUser(8L, 10L);
        when(userMapper.selectOne(any())).thenReturn(user);
        when(userMapper.updateById(user)).thenReturn(0);
        assertThatThrownBy(() -> service(scopeHandler).updateStatus(8L, "1", 1))
                .isInstanceOf(BusinessException.class).hasMessageContaining("刷新");
    }

    @Test
    void allowsInScopeStatusChangeButRefusesTransferOutsideScope() {
        DataPermissionHandler scopeHandler = mock(DataPermissionHandler.class);
        when(scopeHandler.getCurrentUserDataPermission()).thenReturn(departmentScope());
        User user = activeUser(8L, 10L);
        when(userMapper.selectOne(any())).thenReturn(user);
        when(userMapper.updateById(user)).thenReturn(1);
        UserServiceImpl service = service(scopeHandler);

        service.updateStatus(8L, "1", 1);
        assertThat(user.getStatus()).isEqualTo("1");
        verify(userMapper).updateById(user);

        UserDTO payload = new UserDTO();
        payload.setId(8L);
        payload.setDeptId(20L);
        assertThatThrownBy(() -> service.update(payload)).isInstanceOf(BusinessException.class);
        verify(userMapper, times(1)).updateById(any(User.class));
    }

    @Test
    void roleGrantRequiresItsOwnPermissionAndAnEnabledRoleTheActorHolds() {
        DataPermissionContext scope = departmentScope();
        assertThatThrownBy(() -> access.checkRoleChanges(scope, Collections.singleton(3L), Collections.emptySet()))
                .isInstanceOf(BusinessException.class);

        when(permissionMapper.selectPermCodesByUserId(7L)).thenReturn(Collections.singletonList("system:role:selectAll"));
        when(roleMapper.getEnabledUserRoles(7L)).thenReturn(Collections.singletonList(role(3L, "3")));
        access.checkRoleChanges(scope, Collections.singleton(3L), Collections.emptySet());
        assertThatThrownBy(() -> access.checkRoleChanges(scope, Collections.singleton(4L), Collections.emptySet()))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void sensitiveOperationRejectsTargetWithAdditionalPermissions() {
        when(permissionMapper.selectPermCodesByUserId(8L)).thenReturn(Collections.singletonList("system:role:update"));
        when(permissionMapper.selectPermCodesByUserId(7L)).thenReturn(Collections.singletonList("system:user:resetPwd"));
        assertThatThrownBy(() -> access.checkSensitiveTarget(activeUser(8L, 10L), departmentScope()))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void genericInterceptorProducesAValidGroupedDepartmentPredicate() throws Exception {
        DataPermissionContext scope = departmentScope();
        scope.setSelf(true);
        DataPermission annotation = ScopedMapper.class.getAnnotation(DataPermission.class);
        DataPermissionContextHolder.set(scope, annotation);

        MybatisConfiguration config = new MybatisConfiguration();
        String sql = "SELECT u.id FROM t_user u WHERE u.status = '0'";
        MappedStatement statement = new MappedStatement.Builder(config, "scoped.select",
                parameter -> new BoundSql(config, sql, Collections.emptyList(), parameter), SqlCommandType.SELECT).build();
        BoundSql bound = statement.getBoundSql(null);
        new DataPermissionInterceptor().beforeQuery(null, statement, null, null, null, bound);
        assertThat(bound.getSql()).contains("AND (u.dept_id IN (10) OR u.id = 7)");
        CCJSqlParserUtil.parse(bound.getSql());
    }

    @Test
    void targetFailureDoesNotExecuteTheTargetTwice() throws Throwable {
        DataPermissionHandler scopeHandler = mock(DataPermissionHandler.class);
        when(scopeHandler.getCurrentUserDataPermission()).thenReturn(departmentScope());
        ProceedingJoinPoint target = mock(ProceedingJoinPoint.class);
        IllegalStateException failure = new IllegalStateException("query failed");
        when(target.proceed()).thenThrow(failure);
        DataPermission annotation = ScopedMapper.class.getAnnotation(DataPermission.class);
        assertThatThrownBy(() -> new DataPermissionAspect(scopeHandler).applyDataPermission(target, annotation))
                .isSameAs(failure);
        verify(target).proceed();
        assertThat(DataPermissionContextHolder.get()).isNull();
    }

    @Test
    void roleMemberListsUseScopedSqlForBothAssignedAndUnassignedUsers() throws Exception {
        MybatisConfiguration config = new MybatisConfiguration();
        String resource = "com/aegis/modules/role/mapper/RoleMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
            new XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse();
        }
        DataPermissionContext scope = departmentScope();
        scope.setSelf(true);
        UserAndRoleQueryDTO dto = new UserAndRoleQueryDTO();
        dto.setRoleId(5L);
        Map<String, Object> params = new HashMap<>();
        params.put("scope", scope);
        params.put("dto", dto);
        for (String list : Arrays.asList("allocatedList", "unallocatedList")) {
            MappedStatement mapper = config.getMappedStatement(RoleMapper.class.getName() + "." + list);
            String sql = mapper.getBoundSql(params).getSql();
            assertThat(sql.replaceAll("\\s+", " ")).containsPattern("AND \\( u.dept_id IN \\( \\? \\) OR u.id = \\? \\)");
            CCJSqlParserUtil.parse(sql);
        }
        MappedStatement enabledRoles = config.getMappedStatement(RoleMapper.class.getName() + ".getEnabledUserRoles");
        MappedStatement custom = config.getMappedStatement(RoleMapper.class.getName() + ".getCustomDeptIds");
        assertThat(enabledRoles.getBoundSql(Collections.singletonMap("userId", 7L)).getSql()).contains("r.status = '0'");
        assertThat(custom.getBoundSql(Collections.singletonMap("userId", 7L)).getSql()).contains("r.status = '0'");
    }

    private UserServiceImpl service(DataPermissionHandler scopeHandler) {
        return new UserServiceImpl(userMapper, deptMapper, userRoleMapper, mock(UserConvert.class),
                mock(TokenService.class), scopeHandler, access);
    }

    private static DataPermissionContext departmentScope() {
        DataPermissionContext scope = new DataPermissionContext();
        scope.setUserId(7L);
        scope.setDeptIds(Collections.singleton(10L));
        return scope;
    }

    private static User activeUser(Long id, Long deptId) {
        User user = new User();
        user.setId(id);
        user.setDeptId(deptId);
        user.setStatus("0");
        user.setVersion(1);
        return user;
    }

    private static Role role(Long id, String scope) {
        Role role = new Role();
        role.setId(id);
        role.setRoleCode("role-" + id);
        role.setDataScope(scope);
        return role;
    }

    @DataPermission(tableAlias = "u", userField = "id")
    private static class ScopedMapper {
    }
}
