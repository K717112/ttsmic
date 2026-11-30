# TtsMic

**让服务器一直以为你在说英语。**

一个 Minecraft Fabric 客户端 mod：把随机英文句子用 Windows 自带 TTS 合成，注入到
[Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat) 的麦克风管线里，走 SVC 自己的
Opus 编码 → `MicPacket` → UDP 发给服务器。

服务端收到的和真人说话**完全一样**：真实的上行语音包、真实的时长、真实可识别的英文内容。

![设置界面](docs/screenshot.png)

<sub>界面里的 30/40 秒是测试时拖出来的值，默认是 210/480 秒。</sub>

---

## 为什么有这个项目

> 由于本人最近在玩一个神秘的英语服务器，AI 自动检测不说英语就会被踢出，所以就有了本项目。

一开始想的是「虚拟声卡 + 朗读」，但那样要装 VB-Cable、要处理设备独占、还会和真实麦克风抢通道。
翻了一遍 SVC 的字节码之后发现根本不需要碰声卡：**SVC 的麦克风在 Java 层就是一个接口**，
换掉它等于在 JVM 里做了个虚拟麦克风。

---

## 原理

### 关键发现：麦克风是一个可以替换的接口

```java
// de.maxhenkel.voicechat.voice.client.microphone.Microphone
public interface Microphone {
    void open() throws MicrophoneException;
    void start(); void stop(); void close();
    boolean isOpen(); boolean isStarted();
    int available();
    short[] read();          // ← 48kHz mono PCM 从这里进来
}
```

而采集线程的循环长这样（`MicThread.run()`）：

```
getMic() → pollMic()（要求 available() >= 960，即 20ms 一帧）
         → pollProcessedAudio()  ← 门控：shouldTransmitAudio()
         → sendAudio() → OpusEncoder.encode() → new MicPacket(bytes, whispering, seq)
         → ClientVoicechatConnection.sendToServer() → UDP
```

所以只要在 `getMic()` 里换掉麦克风实现、让 `shouldTransmitAudio()` 在播报期间返回 true，
**编码、打包、加密、发包全部复用 SVC 原有代码**——服务端看到的就是正常语音包。

### 三个注入点（Mixin，全部打在 SVC 内部，不改它的 jar）

| 目标 | 手段 | 作用 |
|---|---|---|
| `MicThread#getMic()` 里的 `INVOKESTATIC MicrophoneManager.createMicrophone()` | `@Redirect` | 换成 `TtsMicrophone`：真实麦克风 + TTS **混音**，严格 20ms/960 帧的实时节奏；连「没插麦」的机器也能纯合成（原版这里创建失败会直接 `running=false` 停掉采集线程）|
| `MicrophoneProcessor#shouldTransmitAudio()` | `@Inject(RETURN)` | 播报期间强制 `true`，等价于一直按住 PTT。**PTT 和语音激活两种模式都生效**，不需要模拟按键、不需要窗口焦点 |
| `Minecraft#tick()` | `@Inject(TAIL)` | 每 tick 轮询两个 `KeyMapping`（开面板 / 开关） |

下行链路零改动。

### 音频链

```
句子池(105 条口语短句)
   ↓ 随机挑选，3.5~8 分钟随机间隔
Windows SAPI(System.Speech) ── PowerShell ──> WAV(22050Hz mono 16bit, 带磁盘缓存)
   ↓ Java Sound 解码 + 线性重采样
48kHz mono PCM ──> 归一化(峰值 0.55) + 120ms/260ms 包络
   ↓ 切帧
AudioQueue(每帧 960 样本 = 20ms)
   ↓ 严格按 20ms 节奏出队，并与真实麦克风混音
TtsMicrophone.read()
   ↓ SVC 原生：Opus(VOIP) → MicPacket(seq) → UDP → 服务器判定
```

### 两个不显眼但很关键的设计

1. **节奏必须自己控**。物理耳机的 `available()` 天然按 20ms 供给数据；纯合成时如果一直返回
   `960`，采集线程会以 CPU 速度疯狂发包（约一千倍速）。所以 `available()` 用 `nanoTime()`
   自己限速：距上次 `read()` 不足 20ms 就返回 0，采集线程随即 `sleep(5)`。实测 10 帧 216ms ≈ 20ms/帧。
2. **真人优先**。每帧都对真实麦克风求 RMS，超过阈值就把 TTS 压住不发（默认 1000，可关），
   并且在 500ms 内不让 TTS 抢闸门——你说完它再接话，不会盖住你。

---

## 功能

- **随机英文自动播报**：3.5~8 分钟随机间隔（可调 30~3600 秒），105 条口语化短句，不重复抽到同一句
- **游戏内 GUI**（`F9`）：开关、两个间隔滑条、语速、立刻说一句、实时状态
- **开关热键**（`F10`），两个键都能在 `选项 → 控制 → TtsMic` 里改（原版改键界面）
- **现场健康指示**：`SVC: connected, transmitting=YES/no` —— 绿=服务端此刻正在收你的语音包，
  灰=连着但没在说，红=语音没连上（这时候说什么都是自嗨）
- **零依赖虚拟声卡**：不装 VB-Cable、不占用物理麦克风、不往扬声器播放
- **纯客户端**：服务端不需要装任何东西，对服务端来说这就是一个普通玩家在说话

---

## 安装

### 前置 mod（必须）

| 前置 | 说明 |
|---|---|
| **[Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat)**（`voicechat`）| **必需**。本项目所有的注入点都在它内部（`MicThread` / `MicrophoneProcessor` / `Microphone`），没有它就完全不工作。实测版本 `2.6.24+26.1.2` |
| **[Fabric API](https://modrinth.com/mod/fabric-api)** | 本项目**自己不需要**它（只依赖 loader 的 `ClientModInitializer` 和 mixin），但 SVC 生态里常见，装了不会冲突 |

### 运行环境

| 项 | 要求 |
|---|---|
| Minecraft | 26.1.x（开发与实测 26.1.2）|
| Fabric Loader | ≥ 0.18.4（实测 0.19.5）|
| Java | 25（编译产物 class 版本 69；`fabric.mod.json` 里已声明 `java >= 25`）|
| 系统 | **Windows**（TTS 走 `System.Speech`，离线，不需要联网、不需要 API key）|

### 三步装好

1. 把 `ttsmic-<version>.jar` 丢进 `mods/`（和 SVC 放在一起）
2. 启动游戏，进服务器/世界后按 **`F9`** 打开设置面板
3. 确认面板底部是 `SVC: connected`（红色说明语音没连上，先解决语音再谈播报）

> 语音聊天本身必须是开着的（别按 `V` 禁用、别按 `M` 静音）。
> 否则 SVC 的采集线程会走 disabled 分支，永远不采样 —— 那时候发什么都是白发。

> 目前没有做 ModMenu 集成，所以只能游戏内按 `F9` 开面板（不会出现在 ModMenu 的配置按钮里）。

## 配置

`config/ttsmic.properties`（GUI 改的就是它，也可以手改）：

| 键 | 默认 | 说明 |
|---|---|---|
| `enabled` | `true` | 总开关 |
| `startup_delay_seconds` | `25` | 进服后多久开始第一句 |
| `min_interval_seconds` / `max_interval_seconds` | `210` / `480` | 两句之间随机间隔（30~3600）|
| `sapi_voice` | 空 | 留空自动挑第一个英文语音；也可写 `Microsoft Zira Desktop` 之类 |
| `sapi_rate` | `0` | 语速 −10~10 |
| `user_speaking_rms` | `1000` | 真实麦克风超过这个音量就暂停播报（0 = 关闭该功能）|
| `defer_after_user_voice_ms` | `500` | 你说完后多久恢复 |
| `target_peak` | `0.55` | 归一化峰值 |
| `verbose` | `true` | 打印下次播报倒计时 |

句子池在 jar 内 `ttsmic-lines.txt`（105 条），改完重新构建即可。

**间隔怎么选**：如果知道服务端「多久不说话就踢」的阈值，取阈值的 1/3 左右最安全。
30 秒一句、连说十几分钟，从服务端看更像音源而不是人。

---

## 构建

没有 Gradle、没有 Loom、不需要下载 mappings —— 直接对着本机安装的 jar 用 `javac` 编译，
因为本项目的 Mixin **只打在 Simple Voice Chat 的类上，一处都不引用需要 remap 的 Minecraft 成员**，
所以也不需要 refmap。

```cmd
build.cmd
```

`build.cmd` 顶部的路径指向本机 PCL2 的库目录，换机器改那几行即可：

- `26.1.2-Fabric 0.19.5.jar`（Minecraft）
- `voicechat-fabric-2.6.24+26.1.2.jar`
- `fabric-loader-0.19.5.jar`、`sponge-mixin-0.17.4+mixin.0.8.7.jar`、`brigadier-1.2.9.jar`、`slf4j-api-2.0.16.jar`

产物 jar **不包含任何 Minecraft 类**（`unzip -l | grep net/minecraft` 结果为 0），MC 只在编译期当参考。

---

## 目录结构

```
src/main/java/ts/ttsmic/
├── TtsMicMod.java            # 客户端入口：配置、键位、启动引擎
├── Config.java               # 可变的单例配置（GUI 与引擎共享，GUI 关闭时写盘）
├── Keys.java                 # 两个 KeyMapping + 每 tick 轮询
├── TtsEngine.java            # 选句 → 合成 → 入队 → 随机间隔循环
├── Sapi.java                 # PowerShell + System.Speech 生成 WAV（带磁盘缓存）
├── Pcm.java                  # 解码/重采样/归一化/包络/切帧（纯 JDK）
├── AudioQueue.java           # 20ms 帧队列
├── TtsMicrophone.java        # 软件麦克风：限速 + 混音 + 真人优先
├── TtsBridge.java            # 采集线程与引擎之间的共享状态（不含 MC 类型）
├── VoiceHealth.java          # 读 SVC 客户端状态（连接/是否正在发包）
├── TtsConfigScreen.java      # 设置界面
└── mixin/
    ├── MicThreadMixin.java               # 换麦克风
    ├── MicrophoneProcessorMixin.java     # 按住「发送」
    └── MinecraftMixin.java               # 轮询键位
```

`src/test/java/ts/ttsmic/` 下有两个不依赖游戏的探针，可以在没有 Minecraft 的情况下验证核心逻辑：

- `Probe`：SAPI 合成 → 重采样 → 切帧（实测 4.37s 语音 / 209711 样本 / 238 帧 / 缓存命中 1ms）
- `MicProbe`：模拟 SVC 采集循环的限速与混音（实测 10 帧 216ms）

---

## 实测记录

真机（Minecraft 26.1.2 / Fabric 0.19.5 / SVC 2.6.24 / Intel Arc B580 / JDK 25）跑出来的：

```
[TtsMic] TtsMic 1.1.4 loading; enabled=true, voice='<auto en>'
[TtsMic] key binds registered (defaults F9 = open settings, F10 = toggle; rebind in Controls)
[TtsMic] engine up; 105 lines, cache ...\config\ttsmic\cache
[TtsMic] queued #1 (3048ms, synth 1416ms): I think we should build a proper road.
[TtsMic] queued #2 (3378ms, synth 1253ms): Let me finish this row and then I will help.
[TtsMic] queued #3 (3173ms, synth 1193ms): Let me know if you need help with anything.
```

`#3` 之前没有任何手动触发记录 —— 是定时器自己说的。配合 GUI 里
`SVC: connected, transmitting=YES` 和 SVC 麦克风图标亮起，说明音频确实进了 SVC 的编码发送链路。

---

## 踩过的坑

**1. 在 `glfwInit()` 之前解析按键显示名，会把游戏搞崩。**

第一版在 `onInitializeClient` 里打了 `key binds registered (open=F9, toggle=F10)`，
上线即崩：

```
java.lang.IllegalStateException: GLFW error before init: [0x10001]The GLFW library is not initialized
    at com.mojang.blaze3d.platform.Window.checkGlfwError(Window.java:185)
    at com.mojang.blaze3d.platform.Window.<init>...
```

原因是 `KeyMapping#getTranslatedKeyMessage()` 会一路走到 `GLFW.glfwGetKeyName(...)`，
而 Fabric 的客户端入口点在 `glfwInit()` **之前**执行。LWJGL 这个调用不抛异常，
只是给 GLFW 的错误回调塞进 `0x10001`，于是两秒后 MC 初始化窗口时炸掉。

写了个独立 JVM 探针复刻了 MC 的调用顺序，确认了这一点：

```
glfwGetKeyName(-1, 298) BEFORE init:
[callback] code=0x10001 desc=...
  returned: null
glfwInit -> true ; latched=65537
```

修法：`Keys.displaySafe` 门控 —— 窗口就绪（第一次 client tick 或打开设置界面）之前，
绝不解析按键显示名。

**2. 能不能只发 `PlayerState` 的 speaking 标志，不发真实语音包？**

不行。服务端插件最常见的是挂 `MicrophonePacketEvent` 统计「最近说了多少秒」，
只翻标志位既不可靠也容易被交叉校验。本项目发的是真包，所以三种判定口径
（包事件计时 / `PlayerState.speaking` / 服务端 STT 转写语言）都能满足。

---

## 已知限制

- 只有 Windows 实现（`System.Speech` 离线合成）。想更像真人可以换 edge-tts 神经音，但要额外做 mp3 解码。
- 服务端如果统计的是**文字聊天**里的英语而不是语音，本 mod 不覆盖。
- 服务端如果人工听回放，SAPI 的 Zira 音色偏机械（能听懂，但不自然）。
- 单个 jar 只适配 26.1.x；MC 大版本更新后需要重新对着新 jar 校注入点。

## 许可

[MIT](LICENSE)

---

## 后记

由于本人在该服务器死号了，所以本项目不会再维护。

![封号](docs/banned.png)

代码就留在这里，自己构建、自己改都随意。
