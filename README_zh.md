# ProjectZomboidMixin

基于 Sponge Mixin 的 Project Zomboid 运行时补丁框架（Java Agent）。无需修改游戏文件、不依赖任何 Mod Loader，通过 `-javaagent` 注入即可在游戏运行时改动客户端代码。

[English](./README.md)

## 特性

- 字节码级运行时注入，游戏本体零改动
- 基于 Sponge Mixin 编写声明式补丁
- 集成 MixinExtras

## 环境要求

| 项目 | 要求 |
| --- | --- |
| JDK | 21 及以上 |
| Project Zomboid | 官方客户端（需自行提供对应版本的 projectzomboid.jar） |

## 安装

1. 将你游戏目录下的 `projectzomboid.jar` 复制到 `libs/` 目录。该文件仅用于编译期解析游戏内部类，版本需与你准备修改的目标一致。
2. 执行构建：

   ```bash
   ./gradlew shadowJar
   ```

3. 产物位于 `build/libs/ProjectZomboidMixin-1.0.jar`。

## 使用（Steam）

通过 Steam 客户端中的启动选项注入 Agent：

1. 在 Steam 库中右键点击 Project Zomboid，选择 **属性**。
2. 进入 **通用** 选项卡，打开 **启动选项**。
3. 填入 Agent Jar 的完整路径，例如：

   ```
   -javaagent="C:\path\to\ProjectZomboidMixin-1.0.jar"
   ```

4. 启动游戏。控制台出现 `[AgentJar] Mixin loaded successfully!` 即表示注入成功；每个目标类被成功修改时还会打印 `[Agent Diagnostics] >>> Mixin Applied !!!`。

## 项目结构

```
src/main/java/ink/szd/pz_optimize_framework/
├── AgentMain.java              # Agent 入口：初始化 Mixin 并注册转换器
├── bootstrap/                  # Mixin 服务与转换器适配层
│   ├── PZMixinService.java     # 自定义 IMixinService，适配游戏 ClassLoader
│   ├── PZMixinServiceBootstrap.java
│   ├── PZGlobalPropertyService.java
│   ├── PZMixinTransformer.java
│   └── PZClassTransformer.java # 拦截 zombie/* 类并执行 Mixin 转换
└── mixins/
    └── SleepOptionMixin.java   # 示例补丁：睡眠重试间隔 1h -> 10min
```

## 配置

Mixin 声明位于 `src/main/resources/mixins.pz.json`，新增补丁类时需在 `mixins` 数组中注册其简单类名。