# 0.6.1：SM8850 / Android 16 原生崩溃

## 证据与假设

真机 `522770fc` / 2509FPN0BC，SoC 属性 SM8850，Android 16，4 KiB 内存页。0.6.0 打开后可复现进程退出；历史多次及本次启动后新日志均为 `SIGILL / ILL_ILLOPC`，PC `libonnxruntime.so + 0x766968`。不是 Java 可捕获异常。

排序假设及证伪方法：

1. 旧 ORT 的 ARM SME 指令分派兼容性问题：只换 ORT，不换模型和正文，原机推理恢复则支持此假设。
2. 模型/音色资产损坏：若是，重新校验将报错；同一固定输入跨库版本仍应失败。资产此前已在另一真机及电脑实际合成，且分发/本地复制有 SHA-256 校验，故优先级较低。
3. 应用队列或并发释放错误：若是，固定短句的独立单会话推理应通过；多次原始崩溃却位于同一原生指令位置，暂不优先更改队列逻辑。

上游 [microsoft/onnxruntime#27884](https://github.com/microsoft/onnxruntime/issues/27884) 的同芯片、同 OS、同 PC 报告，经维护者说明涉及 SME1/SME2 检测，报告者确认 1.24.4 不再复现。此报告支持候选修复，不替代本设备实测。

## 最小修复

仅将 Android 与默认桌面测试 ORT 从 1.23.2 升至 1.25.1，版本 0.6.1 / code 8；不改模型、前端、音色 ID、书库、阅读进度或系统引擎。未卸载应用、清数据、更改手机安全设置或操作模拟器。

最初试配 1.24.4，但 Maven Central 没有发布该版本 Android AAR，依赖解析明确失败；根据官方 Maven 元数据改为已发布的 1.25.1，而不是编造下载地址或换来路不明的库。是否在此设备解决问题仍需实测。

新增 `KokoroDeviceTest`：在真实 ARM 设备加载同一内置模型，对固定公开中文短句、两个女声和一个男声实际推理；不打开或朗读私人书库。用 `adb -s <serial> shell am instrument -w -r -e class com.example.voicebook.KokoroDeviceTest com.example.voicebook.test/androidx.test.runner.AndroidJUnitRunner` 执行。

首次安装测试 APK 被设备拒绝（INSTALL_FAILED_USER_RESTRICTED: Install canceled by user），因此该次不能记为“模型测试失败”，也不能记为通过。旧版故障证据来自原应用实机复现和新生成的崩溃日志；后续安装授权后必须运行独立推理测试、应用试听与启动复测，才可确认修复。

## 已取得的真机回归结果

测试组件未获安装授权，改用原应用自身独立试听路径验证，不绕过安装限制。`work/check_kokoro_device.py 522770fc` 每次停止并冷启动应用，进入声音设置，只播放内置固定短句，检查进程退出/错误/超时或正常试听结束，完全不读取书库正文。

- 已在仍安装 0.6.0 时执行，结果 `FAIL: app process exited during fixed-text preview`（`work/sigill-preview-red.log`），新崩溃仍为同 PC 的 SIGILL。
- 唯一产品变量为 ORT 版本，覆盖安装 0.6.1 后同一命令结果 `PASS: fixed-text preview finished; app process alive`（`work/sigill-preview-green.log`）。这支持旧库 ARM 指令兼容性的根因判断。
- 主机 42 项测试通过，构建成功，Lint 0 错误 / 15 警告；日志 `work/sigill-fix-build.log`。
- 第二次冷启动同命令也通过（`work/sigill-preview-green-repeat.log`）；随后切换第二个女声试听正常结束，进程仍存活，设备版本核对为 0.6.1 / code 8。
- 本修复回归不等于长时间锁屏播放、所有音色或所有机型都已通过；独立 Android instrumentation 测试仍未执行成功。
- 交付 APK `outputs/声阅-v0.6.1-真机闪退修复.apk`，539259594 字节；SHA-256 `e536ef359b398921f2bc88472cc0ca707975b5133d8561cd907fcfb68e94d04f`。

预防：不能以桌面 JVM 模型测试或安装后 Activity 启动成功代替真实目标芯片的实际推理。新增的独立设备测试与应用试听回归脚本保留，后续推理库升级应执行这些测试，而非仅检查安装成功。
