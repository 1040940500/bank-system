# 银行核心业务系统 (Bank System)

## 项目介绍

这是一个完整的银行核心业务系统，采用前后端分离架构，实现了银行的核心业务功能，包括账户管理、交易处理、客户服务等。

## 技术栈

### 后端技术
- **框架**: Spring Boot 3.1.5
- **语言**: Java 17
- **ORM**: MyBatis-Plus 3.5.3.1
- **数据库**: MySQL 8.0.33
- **缓存**: Redis
- **安全**: JWT Token认证
- **构建工具**: Maven

### 前端技术
- **框架**: Vue 3 + Vite
- **UI组件库**: Element Plus 2.13.2
- **状态管理**: Pinia 3.0.4
- **路由**: Vue Router 5.0.2
- **HTTP客户端**: Axios 1.13.4
- **图表**: ECharts 6.0.0

## 系统架构

### 后端架构 (MVC + 分层架构)
```
com.bank.system/
├── common/          # 通用组件
├── config/          # 配置类
├── controller/      # 控制器层
├── entity/          # 实体类
├── interceptor/     # 拦截器
├── mapper/          # 数据访问层
├── service/         # 业务逻辑层
├── task/            # 定时任务
└── utils/           # 工具类
```

### 前端架构 (模块化设计)
```
src/
├── components/      # 公共组件
├── router/          # 路由配置
├── utils/           # 工具函数
├── views/           # 页面组件
└── assets/          # 静态资源
```

## 核心功能

### 1. 账户管理模块
- **账户开户/销户**
- **余额查询**
- **账户状态管理**
- **银行卡号生成**

### 2. 交易处理模块
- **存款/取款**
- **转账汇款**
- **交易流水记录**
- **余额实时更新**

### 3. 客户管理模块
- **客户注册/登录**
- **客户信息管理**
- **身份认证**

### 4. 后台管理模块
- **员工管理**
- **风险控制**
- **清算结算**
- **统计分析**

## 安全设计

### 认证授权机制
- **JWT Token认证**
- **密码加密存储**
- **接口权限控制**
- **CORS跨域配置**

### 数据安全
- **交易密码验证**
- **余额校验**
- **事务一致性**
- **操作日志记录**

## 数据库设计

### 核心表结构
- **t_account** - 账户主表
- **t_customer** - 客户信息表  
- **t_transaction_log** - 交易流水表
- **t_deposit** - 存款产品表

## 安装部署

### 后端部署
1. **环境要求**
   - JDK 17+
   - MySQL 8.0+
   - Redis 6.0+

2. **配置修改**
   - 修改 `application.yml` 中的数据库连接信息
   - 配置Redis连接信息

3. **构建运行**
   ```bash
   # 构建项目
   mvn clean package
   
   # 运行项目
   java -jar bank-system-0.0.1-SNAPSHOT.jar
   ```

### 前端部署
1. **环境要求**
   - Node.js 16+

2. **安装依赖**
   ```bash
   cd bank-system-frontend
   npm install
   ```

3. **开发运行**
   ```bash
   npm run dev
   ```

4. **生产构建**
   ```bash
   npm run build
   ```

## 项目结构

```
├── bank-system-backend/  # 后端项目
│   ├── src/              # 源码目录
│   ├── pom.xml           # Maven配置
│   └── application.yml   # 应用配置
├── bank-system-frontend/ # 前端项目
│   ├── src/              # 源码目录
│   ├── package.json      # npm配置
│   └── vite.config.js    # Vite配置
└── README.md             # 项目说明
```

## API文档

### 核心API
- **账户管理**: `/api/account/*`
- **认证管理**: `/api/auth/*`
- **客户管理**: `/api/customer/*`
- **员工管理**: `/api/staff/*`
- **系统管理**: `/api/system/*`
- **增值服务**: `/api/value-added/*`

## 技术亮点

1. **现代化技术栈**: Spring Boot 3 + Vue 3 组合
2. **完整的安全体系**: JWT + 权限控制
3. **数据库设计**: 合理的表结构和关系
4. **代码规范**: 清晰的包结构和命名
5. **前后端分离**: 标准的RESTful API设计
6. **定时任务**: 支持清算和结算任务
7. **高性能**: Redis缓存优化

## 扩展方向

1. **微服务改造**: 将单体应用拆分为微服务
2. **分布式事务**: 引入Seata等分布式事务解决方案
3. **缓存优化**: Redis集群、缓存策略优化
4. **监控体系**: 引入Prometheus + Grafana监控
5. **容器化部署**: Docker + Kubernetes部署

## 许可证

MIT License

## 联系信息

如有问题或建议，欢迎联系项目维护者。