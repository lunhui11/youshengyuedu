# 声阅中文音色升级调研

核查日期：2026-10-20。仅查阅上游项目、模型发布者和官方模型配置；未下载大模型，未试听，未做真机性能测量。

## 结论

首选试验 **Kokoro v1.1-zh / sherpa-onnx 的 kokoro-multi-lang-v1_1**，先用固定公开小说式短句试听，再决定是否替换 AISHELL3 low。它是合理候选，不是已经证明达到商业有声书品质的成品。不能通过把旧声音改名为“御姐”或调整音高实现同等效果。

- 上游 82M 参数、中文专业录音数据、Apache-2.0；官方也说明此版不是对前代所有声音的严格升级。[模型卡](https://huggingface.co/hexgrad/Kokoro-82M-v1.1-zh)
- sherpa 官方版本 24 kHz，103 声线：55 中文女声、45 中文男声、3 英语女声；有 Android 引擎 APK 和 Kotlin API。[官方试听及 Android 入口](https://k2-fsa.github.io/sherpa/onnx/tts/all/Chinese-English/kokoro-multi-lang-v1_1.html)
- 导出者仓库查询：model.onnx 325,631,784 字节，voices.bin 53,790,720 字节，另需词典与前端数据。不能把 82M 参数误说成 82 MB 下载量；运行内存还包括推理工作区与缓冲，未测不报固定数。[导出模型文件](https://huggingface.co/csukuangfj/kokoro-multi-lang-v1_1/tree/main)
- 官方同时列出 int8 包，可优先比较体积、速度与音质，但量化并不保证相同品质。[官方模型目录](https://github.com/k2-fsa/sherpa/blob/master/docs/source/onnx/tts/pretrained_models/kokoro.rst)
- 官方元信息能证明语言与性别，不能证明“御姐、少女、萝莉”。风格必须试听标注为主观听感，不冒充上游标签。
- Android CPU 可用有官方实现证据；本项目目标设备实时率、首声延迟、发热、电耗、峰值 RAM 尚未验证。验收须测连续播放和后台切换，不只运行一次合成。
- sherpa 示例前端配置包含 espeak-ng-data；集成前须逐项审核其代码/数据许可证及分发义务，不能仅凭模型 Apache-2.0 就宣称整个新依赖链同许可证。也不能把 Kokoro ONNX 直接替换现有 VITS 文件：输入与中文前端不同。

## MeloTTS：备选，不解决丰富风格需求

[官方项目](https://github.com/myshell-ai/MeloTTS)声明可 CPU 实时推理，代码 MIT；[中文模型卡](https://huggingface.co/myshell-ai/MeloTTS-Chinese)标记 MIT。[实际配置](https://huggingface.co/myshell-ai/MeloTTS-Chinese/blob/main/config.json)采样率 44.1 kHz，但可公开选择的 spk2id 仅有 ZH:1。n_speakers=256 是模型配置容量，不等于 256 个可用中文音色。其 Python/BERT 前端也需移动端适配，不能由桌面 CPU 声明推导手机性能。故本轮不优先投入。

## 在线 / 已装 MultiTTS

[edge-tts 上游](https://github.com/rany2/edge-tts)明确调用微软在线语音服务；不是可离线内置的音色权重，也不是微软官方支持的 Android SDK。它可枚举音色、调节速度音高，但不支持任意自定义 SSML/情感风格。开源客户端不自动赋予对远端服务的稳定性、配额或商业许可保证。

MultiTTS 是系统 TTS 路由，不等于某一个固定声库；声音品质、是否联网、是否付费取决于手机当前装载的源。接它的云端源，待朗读文本会交给该引擎及其服务商，必须先向用户说明并取得选择；不要后台默认发送整本私人小说。

用户需决定的唯一关键取舍：**坚持手机离线，允许较大模型且接受先试听筛选；还是允许联网/可能付费，换取更多商业风格声音。** 推荐保留离线为默认、在线明确选择，不静默降级云端。

## 下一步验收

1. 先提供候选女声同一句旁白和对白试听；“成熟/清亮”等标签由听感确认。
2. 用户选定后才做模型或外部引擎接入。下载大小和许可证先核对，不自动安装第三方 APK。
3. 仅在真实 USB 设备测首声延迟、持续实时率、峰值内存、30 分钟后台播放与段落跳转；不在模拟器安装。
