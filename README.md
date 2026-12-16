<div align="center">

[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-2.7.18-brightgreen.svg)](https://spring.io/projects/spring-boot)
[![Java](https://img.shields.io/badge/Java-1.8+-orange.svg)](https://www.oracle.com/java/technologies/javase-jdk8-downloads.html)
[![MySQL](https://img.shields.io/badge/MySQL-5.7+-blue.svg)](https://www.mysql.com/)
[![Redis](https://img.shields.io/badge/Redis-6.0+-red.svg)](https://redis.io/)
[![License](https://img.shields.io/badge/License-MIT-green.svg)](https://opensource.org/licenses/MIT)
[![Ask DeepWiki](https://deepwiki.com/badge.svg)](https://deepwiki.com/OOMEcho/aegis)
<a href="https://atomgit.com/OOMEcho/aegis"><img src="https://atomgit.com/OOMEcho/aegis/star/badge.svg" alt="AtomGit" height="20" /></a>

## 🍟 如果您觉得有帮助，请点右上角 "Star" 支持一下谢谢


</div>

## 🌟 项目介绍

Aegis是一个功能完整的企业级RBAC(Role-Based Access Control)权限管理系统，采用前后端分离架构设计。系统以权限为核心，
通过用户 -> 角色 -> 权限完成授权，菜单路由与接口资源都通过权限进行关联和控制，可作为企业应用开发的基础框架。

本仓库为 **JDK 1.8 + Spring Boot 2.7.18 + Spring Security 5.7.11** 版本，与 JDK 21 版本（[aegis (jdk21 分支)](https://github.com/OOMEcho/aegis/tree/jdk21)）功能保持一致。

### ✨ 核心特性

- 🔐 **多样化认证**: 支持密码、邮箱、短信多种登录方式
- 🔑 **Token认证**: 基于Opaque Token + Redis的认证机制，支持Token刷新与即时失效
- 🧩 **会话控制**: 单设备登录、在线状态展示、支持强制下线
- 🛡️ **细粒度权限控制**: 权限编码驱动菜单与资源，URL级、按钮级、数据级多层权限控制
- 📊 **数据权限**: 支持按用户、部门、自定义等多种数据权限范围
- 📁 **多存储支持**: 支持本地、MinIO、阿里云OSS、腾讯云COS多种文件存储
- 📝 **操作审计**: 登录日志、操作日志完整记录
- 🚫 **防重复提交**: 内置防重复提交机制
- 🌍 **IP地理位置**: 基于ip2region的IP地理位置识别
- 📋 **Excel导入导出**: 支持Excel文件的导入导出功能
- 📧 **邮件服务**: 内置邮件发送功能
- 🚦 **接口限流**: 基于Redis的分布式限流控制
- 🎭 **数据脱敏**: 支持多种脱敏类型的数据保护
- ⏰ **定时任务**: 支持系统通知自动发布等定时任务功能
- 🔍 **接口文档**: 集成Knife4j提供完整的API文档

## 🔗 相关项目

- 点击跳转[前端仓库](https://github.com/OOMEcho/aegis-vue)
- 点击跳转[JDK 21 版本后端仓库](https://github.com/OOMEcho/aegis/tree/jdk21)

## 🌐 在线演示

- 点击跳转[演示地址](https://aegis.oomecho.cn)
  > **演示环境会定期重置，请勿存放重要数据。**

## 🔐 默认账号

- 管理员账号：
    - 账号：`admin`
    - 密码：`123456`
- 普通用户账号：
    - 账号：`visitor`
    - 密码：`123456`

## 🏗️ 技术架构

### 后端技术栈

| 技术 | 版本     | 描述 |
|------|--------|------|
| Spring Boot | 2.7.18 | 基础框架 |
| Spring Security | 5.7.11 | 安全框架 |
| Redis | -      | Token会话存储 |
| MyBatis-Plus | 3.5.12 | ORM框架 |
| Redis | -      | 缓存中间件 |
| MySQL | 5.7+   | 关系型数据库 |
| HikariCP | -      | 数据库连接池 |
| MapStruct | 1.6.3  | 对象映射 |
| Knife4j | 4.5.0  | API文档 |
| FastExcel | 1.3.0  | Excel处理 |
| UserAgentUtils | 1.21   | 浏览器解析 |

## 🚀 快速开始

### 环境要求

- ☕ JDK 1.8+
- 🗄️ MySQL 5.7+
- 📦 Redis 6.0+
- 🔨 Maven 3.6+

### 本地开发

1. **克隆项目**
```bash
git clone https://github.com/OOMEcho/aegis.git
cd aegis
```

2. **数据库初始化**
```bash
# 创建数据库
mysql -u root -p
CREATE DATABASE aegis CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

# 导入表结构和初始数据
mysql -u root -p aegis < src/main/resources/script/aegis.sql
mysql -u root -p aegis < src/main/resources/script/data.sql
```

3. **配置修改**

编辑 `src/main/resources/application.yml` 配置文件：

```yaml
spring:
  datasource:
    url: jdbc:mysql://127.0.0.1:3306/aegis?serverTimezone=Asia/Shanghai&useSSL=false
    username: your_mysql_username
    password: your_mysql_password

  redis:
    host: 127.0.0.1
    port: 6379
    password: your_redis_password
    database: 1

  mail:
    host: smtp.163.com
    username: your_email@163.com
    password: your_email_authorization_code  # 邮箱授权码，不是登录密码

# Token配置
token:
  access-expiration: 900   # 15分钟
  refresh-expiration: 604800  # 7天

# 文件存储配置
file:
  upload:
    platform: LOCAL  # 可选: LOCAL, MINIO, ALIYUN_OSS, TENCENT_COS
    local:
      path: /opt/uploads/
```

4. **启动应用**
```bash
# 编译项目
./mvnw clean compile

# 启动应用
./mvnw spring-boot:run

# 或指定环境
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

5. **访问应用**
- 应用地址: http://localhost:8080
- API文档: http://localhost:8080/doc.html (用户名/密码: aegis/aegis)

### Docker部署

```bash
# 构建镜像
docker build -t aegis .

# 运行容器
docker run -p 8088:8088 -d aegis
```

## 📦 功能模块

### 🎯 核心模块

| 模块 | 功能描述 |
|------|----------|
| **用户管理** | 用户增删改查、状态管理、密码重置、在线状态、强制下线 |
| **角色管理** | 角色配置、权限分配、数据权限设置 |
| **权限管理** | 权限编码维护、状态控制 |
| **资源管理** | URL/Method与权限映射 |
| **菜单管理** | 菜单配置、权限关联、路由管理 |
| **部门管理** | 组织架构、层级管理、部门权限 |
| **字典管理** | 系统字典、配置管理 |
| **日志管理** | 操作日志、登录日志、导出 |
| **文件管理** | 文件上传、存储管理、访问控制 |
| **通知公告** | 系统通知、公告发布、消息推送、定时发布 |
| **IP白名单** | 访问控制、安全防护 |
| **限流控制** | 接口访问频率限制、防刷机制 |
| **数据脱敏** | 敏感数据保护、多种脱敏规则 |

### 🔒 安全特性

#### 认证机制
- **密码认证**: 传统用户名密码登录
- **邮箱认证**: 邮箱验证码登录
- **短信认证**: 手机短信验证码登录
- **RSA加密**: 密码传输加密保护

#### 权限控制
- **权限模型**: 用户 -> 角色 -> 权限
- **URL级权限**: 资源与权限映射控制接口访问
- **菜单级权限**: 菜单与权限关联控制路由
- **按钮级权限**: 细粒度操作权限控制
- **数据级权限**: 行级数据访问控制

#### 数据权限类型
- **全部数据权限**: 无限制访问
- **自定义数据权限**: 按指定部门范围
- **部门数据权限**: 按所属部门
- **部门及以下数据权限**: 按部门层级
- **仅本人数据权限**: 仅访问本人数据

### 📁 文件存储

支持多种存储后端，通过配置切换：

```yaml
file:
  upload:
    platform: LOCAL  # LOCAL, MINIO, ALIYUN_OSS, TENCENT_COS
```

- **本地存储**: 适用于开发和小规模部署
- **MinIO**: 兼容S3的开源对象存储
- **阿里云OSS**: 阿里云对象存储服务
- **腾讯云COS**: 腾讯云对象存储服务

## 🏛️ 系统架构

### 包结构
```
com.aegis/
├── AegisApplication.java          # 应用启动类
├── common/                        # 公共组件
│   ├── constant/                  # 系统常量
│   ├── datascope/                # 数据权限
│   ├── domain/                   # 通用DTO/VO
│   ├── event/                    # 事件驱动
│   ├── exception/                # 全局异常处理
│   ├── file/                     # 文件存储抽象
│   ├── limiter/                  # 限流功能
│   ├── log/                      # 操作日志
│   ├── mask/                     # 数据脱敏
│   ├── result/                   # 统一响应封装
│   └── validator/                # 自定义验证器
├── config/                       # 配置类
│   ├── security/                 # Spring Security配置
│   ├── redis/                    # Redis配置
│   ├── mp/                       # MyBatis-Plus配置
│   ├── jackson/                  # JSON序列化配置
│   └── mvc/                      # Web MVC配置
├── modules/                      # 业务模块
│   ├── common/                   # 公共接口(注册、个人信息等)
│   ├── user/                     # 用户管理
│   ├── role/                     # 角色管理
│   ├── permission/               # 权限管理
│   ├── resource/                 # 资源管理
│   ├── menu/                     # 菜单管理
│   ├── dept/                     # 部门管理
│   ├── dict/                     # 数据字典
│   ├── log/                      # 系统日志
│   ├── file/                     # 文件管理
│   ├── notice/                   # 通知公告(含定时任务)
│   └── whitelist/                # IP白名单
└── utils/                        # 工具类
```

### 数据库设计

编辑实体使用 `version` 校验并发更新。创建与修改信息分别使用 `create_by`、`create_time` 和 `update_by`、`update_time`。删除规则按数据用途区分。

| 数据 | 删除和复用规则 |
| --- | --- |
| 用户 | 停用保留角色与联系方式。删除保留用户名和 ID，释放邮箱、手机号，清除角色绑定并使会话失效。正常用户必须填写邮箱。 |
| 角色、部门 | 逻辑删除，`deleted` 为 0 表示正常、1 表示已删除。角色编码不可修改或复用，删除部门同时清理其角色数据范围关联。 |
| 权限、字典 | 只支持停用。权限编码、字典类型及键值创建后不可修改。停用字典项保留历史标签。 |
| 菜单、资源、白名单 | 物理删除后可重建。删除菜单时清理权限关联。停用或删除资源后，无其他规则匹配的接口登录即可访问。 |
| 通知、文件 | 通知保留发布和撤销记录。文件先逻辑删除，调度任务再删除存储对象并重试失败项。 |

#### 已有数据库升级注意事项

`aegis.sql` 和 `data.sql` 用于初始化新库。建表脚本包含删表语句，请勿直接在已有业务库执行。

升级前请备份数据库并检查以下数据，确认处理方案后再切换应用与表结构。

- 权限、资源、白名单不再读取 `deleted` 标记。旧表中已逻辑删除的记录若仍保留，可能重新参与授权或开放接口。请先核对并隔离这些记录，再移除字段。
- 检查包括已删除角色在内的全部角色编码是否重复。分别检查资源表、白名单表中保留记录的请求方法与路径组合是否重复。处理冲突后再建立对应唯一索引。
- 确认旧版资源及白名单缓存已失效，复核公开接口和受限接口的实际访问范围。

#### 日志保留

自动清理默认关闭。开启调度并设置 `LOG_RETENTION_ENABLED=true` 后，分别通过 `LOGIN_LOG_RETENTION_DAYS` 和 `OPERATION_LOG_RETENTION_DAYS` 指定登录日志、操作日志保留天数。未设置或非正数表示该类日志不清理。任务按服务时区运行，默认每天 03:00 执行，可用 `LOG_RETENTION_CRON` 调整。每批永久删除最多 1000 条早于当天零点减去保留天数的记录，直到不足一批。

#### 核心表结构

- `t_user` - 用户信息表
- `t_role` - 角色信息表
- `t_user_role` - 用户角色关联表
- `t_permission` - 权限表
- `t_role_permission` - 角色与权限关联表
- `t_menu` - 菜单表
- `t_menu_permission` - 菜单与权限关联表
- `t_resource` - 资源与权限映射表
- `t_whitelist` - 白名单表
- `t_dept` - 部门信息表
- `t_role_dept` - 角色和部门关联表
- `t_sys_operate_log` - 操作日志表
- `t_sys_login_log` - 登录日志表
- `t_dictionary` - 字典表
- `t_notice` - 通知公告表
- `t_notice_user` - 通知接收记录表
- `t_file_metadata` - 文件元数据表

## 🔧 开发指南

### API接口规范

系统采用RESTful API设计规范：

- **GET** - 查询操作
- **POST** - 创建操作
- **PUT** - 更新操作
- **DELETE** - 删除操作

### 统一响应格式

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {},
  "timestamp": "2024-01-01T12:00:00"
}
```

### 权限注解使用

```java
// 数据权限控制
@DataPermission(deptField = "dept_id", userField = "create_by", tableAlias="alias")
public List<User> selectUserList(UserQuery query);

// 操作日志记录
@OperationLog(moduleTitle = "用户管理", businessType = BusinessType.INSERT)
public String createUser(UserDTO dto);

// 防重复提交
@PreventDuplicateSubmit
public String submitForm(FormDTO dto);

// 接口限流
@RateLimiter(time = 60, count = 10, message = "访问过于频繁")
public String limitedApi();

// 数据脱敏
@DataMask(type = MaskTypeEnum.PHONE)
private String phoneNumber;

@DataMask(type = MaskTypeEnum.ID_CARD)
private String idCard;
```

### 自定义验证器

```java
@EnumString(value = {"0", "1"}, message = "状态只允许为0或1")
private String status;
```

## 📊 API文档

系统集成了Knife4j，提供完整的API文档和在线测试功能。

- **文档地址**: http://localhost:8080/doc.html
- **访问认证**: 用户名和密码均为 `aegis`

API文档包含：
- 完整的接口列表
- 请求参数说明
- 响应数据结构
- 在线测试功能
- 示例代码生成

## 🧪 测试

```bash
# 运行所有测试
./mvnw test

# 运行特定测试类
./mvnw test -Dtest=UserServiceTest

# 生成测试覆盖率报告
./mvnw test jacoco:report
```

## 📚 部署

### 生产环境部署

1. **构建应用**
```bash
./mvnw clean package -Dmaven.test.skip=true
```

2. **配置生产环境**
```yaml
spring:
  profiles:
    active: prod

knife4j:
  enable: false  # 生产环境关闭API文档
  production: true

logging:
  level:
    com.aegis: INFO  # 生产环境日志级别
```

3. **启动应用**
```bash
java -jar target/aegis-1.0.0.jar
```

### Docker Compose部署

```yaml
version: '3.8'
services:
  aegis:
    build: .
    ports:
      - "8088:8088"
    environment:
      - SPRING_PROFILES_ACTIVE=prod
      - SPRING_DATASOURCE_URL=jdbc:mysql://mysql:3306/aegis
    depends_on:
      - mysql
      - redis

  mysql:
    image: mysql:5.7
    environment:
      MYSQL_ROOT_PASSWORD: aegis
      MYSQL_DATABASE: aegis
    ports:
      - "3306:3306"

  redis:
    image: redis:6-alpine
    ports:
      - "6379:6379"
```

## 🤝 贡献指南

我们欢迎社区贡献！请遵循以下步骤：

1. Fork 本仓库
2. 创建特性分支 (`git checkout -b feature/amazing-feature`)
3. 提交更改 (`git commit -m 'Add some amazing feature'`)
4. 推送到分支 (`git push origin feature/amazing-feature`)
5. 提交 Pull Request

### 开发规范

- 遵循阿里巴巴Java开发手册
- 使用统一的代码格式化配置
- 编写必要的单元测试
- 更新相关文档

## 📄 许可证

本项目基于 [MIT License](LICENSE.txt) 许可证开源。

## 👥 团队

- **OOMEcho** - 项目负责人 - [228389787@qq.com](mailto:228389787@qq.com)

## 🙏 致谢

感谢以下开源项目：

- 🔥 [JetBrains](https://www.jetbrains.com/)- 世界最好的IDE
- 🔥 [LINUX DO](https://linux.do/)- 全网最火社区
- 🔥 [AtomGit](https://atomgit.com/OOMEcho/aegis) - 在国内托管本项目，帮助中国大陆用户更快访问项目与下载 Release
- [Spring Boot](https://spring.io/projects/spring-boot) - 基础框架
- [Spring Security](https://spring.io/projects/spring-security)- 安全框架
- [MyBatis-Plus](https://baomidou.com/) - ORM增强工具
- [MySQL](https://www.mysql.com/) - 关系型数据库
- [Redis](https://redis.io/) - 高性能缓存数据库
- [Lombok](https://projectlombok.org/)- Java简化工具
- [MapStruct](https://mapstruct.org/) - Java对象映射工具
- [ip2region](https://github.com/lionsoul2014/ip2region) - IP地理位置库
- [Knife4j](https://doc.xiaominfo.com/) - API文档工具
- [Hutool](https://hutool.cn/) - Java工具类库

## ❓ 常见问题

<details>
<summary>如何修改默认的管理员账号？</summary>

在数据库中修改 `t_user` 表的默认管理员记录，或通过管理界面创建新的管理员账号。
</details>

<details>
<summary>如何配置邮件服务？</summary>

修改 `application.yml` 中的邮件配置，确保SMTP服务器地址、端口、用户名和密码正确。
</details>

<details>
<summary>如何切换文件存储方式？</summary>

修改 `application.yml` 中的 `file.upload.platform` 配置，并配置对应的存储服务参数。
</details>

<details>
<summary>如何自定义数据权限？</summary>

在Service方法上使用 `@DataPermission` 注解，并指定相应的别名参数。
</details>

<details>
<summary>如何配置接口限流？</summary>

在Controller方法上使用 `@RateLimiter` 注解，可配置限流时间、次数和限流类型。
</details>

<details>
<summary>如何使用数据脱敏功能？</summary>

在DTO字段上使用 `@DataMask` 注解，指定脱敏类型即可自动脱敏输出。
</details>

<details>
<summary>如何添加定时任务？</summary>

在方法上使用 `@Scheduled` 注解，参考 `NoticeScheduledTask` 类的实现方式。
</details>

## 📞 支持

如果您在使用过程中遇到问题，可以通过以下方式寻求帮助：

- 📧 邮件: [228389787@qq.com](mailto:228389787@qq.com)
- 🐛 Issue: [提交Issue](https://github.com/OOMEcho/aegis/issues)
- 📖 文档: [项目Wiki](https://github.com/OOMEcho/aegis/wiki)

---

<div align="center">

**如果这个项目对您有帮助，请给它一个 ⭐ Star！**

Made with ❤️ by [OOMEcho](https://github.com/OOMEcho)

</div>
