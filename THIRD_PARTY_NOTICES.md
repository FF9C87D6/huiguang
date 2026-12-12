# 第三方组件与模型许可

绘光导图本身以 **GPLv3** 发布（见 `LICENSE`）。下面是随包/按需使用的第三方内容。

## 随 APK 分发的代码依赖

| 组件 | 许可 |
|---|---|
| AndroidX / Jetpack Compose | Apache-2.0 |
| Kotlin / kotlinx.serialization / kotlinx.coroutines | Apache-2.0 |
| OkHttp | Apache-2.0 |
| Coil | Apache-2.0 |
| Haze | Apache-2.0 |
| Miuix (top.yukonga.miuix.kmp) | Apache-2.0 |
| LiteRT（`com.google.ai.edge.litert:litert` / `:litert-gpu`，P7-2 起） | Apache-2.0 |
| PDFBox-Android（`com.tom-roush:pdfbox-android`，1.3.13 起，PDF 文字层解析） | Apache-2.0（Android 移植版，上游 Apache PDFBox） |
| BouncyCastle（PDFBox 传递依赖，加密 PDF 用；`org/bouncycastle/pqc/**` 的测试向量资源已在打包时排除） | MIT |
| JUnit 4（仅 `:core` 单测，**不进 APK**） | Eclipse Public License 1.0 |
| Guava / androidx.lifecycle / kotlinx-coroutines-guava（LiteRT 传递依赖） | Apache-2.0 |
| PP-OCRv6 预处理移植件（`platform-android/.../ppocr/OcrPreprocessing.kt`） | Apache-2.0（PaddlePaddle / HuggingFace 团队） |
| `TorchUint8Resize.kt`（PyTorch uint8 双线性移植） | BSD-3-Clause（PyTorch，文件头保留完整声明） |

以上均为与 GPLv3 兼容的宽松许可；分发本 App 时保留各自的许可与版权声明。

## 模型权重（**不随 APK 分发**，由用户下载或导入）

| 模型 | 来源 | 许可 |
|---|---|---|
| 小米 OCR-0（GGUF 量化） | `prithivMLmods/Xiaomi-OCR-0-GGUF`（基于 `xiaomi-research/Xiaomi-OCR-0`） | Apache-2.0 |
| PaddleOCR-VL 1.8 | `PaddlePaddle/PaddleOCR-VL-1.8-GGUF` | Apache-2.0 |
| Gemma 4 E4B | `litert-community/gemma-4-E4B-it-litert-lm` | Apache-2.0，另受 Gemma 使用条款约束 |
| Qwen2.5-VL 3B | `ggml-org/Qwen2.5-VL-3B-Instruct-GGUF` | Apache-2.0 |
| Qwen2.5 1.5B | `Qwen/Qwen2.5-1.5B-Instruct-GGUF` | Apache-2.0 |
| PP-OCRv6 Small（det 640 + rec 320/640/960 + characters.json） | `litert-community/PP-OCRv6-Small-LiteRT`（转换自 `PaddlePaddle/PP-OCRv6_small_{det,rec}_safetensors`） | Apache-2.0 |

> PP-OCRv6 的 `characters.json` 是 18,710 词的固定词表，**必须原样使用**（SHA-256 已写进
> `ModelCatalog`）；改动会让 CTC 解码错位。

## 将来的推理运行时

- llama.cpp：MIT（P7 编入 `arm64-v8a` 的 `.so` 时需保留其 LICENSE）
- LiteRT-LM（`com.google.ai.edge.litertlm:litertlm-android`）：Apache-2.0

## 说明

- 模型权重体积大、许可各自独立，本仓库不包含任何 `.gguf` / `.litertlm` 文件。
- App 内「关于 → 开源」只做了摘要；发布二进制时请把本文件与 `LICENSE` 一并附上。
