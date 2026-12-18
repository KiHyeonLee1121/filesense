# 출처와 재배포 조건

| 항목 | 고정 버전/출처 | 라이선스 및 포함 파일 |
|---|---|---|
| ONNX Runtime Java | 1.24.3, [Maven Central](https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime/1.24.3/), [공식 Java 안내](https://onnxruntime.ai/docs/get-started/with-java.html) | MIT. `licenses/ONNX-Runtime-MIT.txt`; 배포 JAR에서 추출한 `ONNX-Runtime-ThirdPartyNotices.txt` 포함. CPU native 라이브러리는 원본 JAR 내부에 있음. |
| Qwen3-0.6B | [Qwen 모델](https://huggingface.co/Qwen/Qwen3-0.6B), [ONNX 변환본](https://huggingface.co/onnx-community/Qwen3-0.6B-ONNX/tree/79346d370dfae34801d26993fda9ae2372900fd0) | Apache-2.0. licenses/Qwen3-LICENSE.txt 및 [변경 내역](LOCAL_AI.md) 참조. |
| FlatLaf | [3.6.1, Maven Central](https://repo.maven.apache.org/maven2/com/formdev/flatlaf/3.6.1/) | Swing 화면 테마. Apache-2.0, licenses/FlatLaf-LICENSE.txt 포함. 외부 설치 없이 동작하며 네이티브 확장 기능은 끔. |
| JNA | 5.15.0, [Maven Central](https://repo.maven.apache.org/maven2/net/java/dev/jna/jna/5.15.0/), [공식 라이선스](https://github.com/java-native-access/jna/blob/5.15.0/LICENSE) | Apache-2.0 또는 LGPL-2.1 중 Apache-2.0 선택. `JNA-LICENSE.txt`, `Apache-2.0.txt` 포함. 원본 JAR 유지. |
| all-MiniLM-L6-v2 | [Sentence Transformers 모델 카드](https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2) | Apache-2.0. 원본 모델 카드 `MiniLM-model-card.md`와 Apache-2.0 전문 포함. |
| MiniLM ONNX INT8 및 vocab | [Xenova 변환본](https://huggingface.co/Xenova/all-MiniLM-L6-v2/tree/751bff37182d3f1213fa05d7196b954e230abad9), revision `751bff37182d3f1213fa05d7196b954e230abad9` | Apache-2.0. 변환본 모델 카드 `Xenova-model-card.md` 포함. 가중치는 변경하지 않음. |
| Java/Swing | [Oracle Desktop API](https://docs.oracle.com/en/java/javase/17/docs/api/java.desktop/java/awt/Desktop.html) | 실행 패키지에 [Eclipse Temurin 21.0.13.1+2 JRE](https://github.com/adoptium/temurin21-binaries/releases/tag/jdk-21.0.13.1%2B2) Windows x64 포함. 라이선스는 runtime/legal 참조. |
| UI/사전/예제 데이터 | 이 작업에서 새로 작성 | FileSense 로고는 사용자가 제공한 PNG 원본을 resources/filesense/brand.png로 포함. 아이콘은 Java2D로 직접 그리며 시스템 글꼴을 사용. Codex를 활용해 Swing 화면과 상호작용을 작성함. |

의미 검색과 pooling 참고: [Sentence Transformers 의미 검색](https://www.sbert.net/examples/sentence_transformer/applications/semantic-search/README.html), [ONNX 실행 안내](https://sbert.net/docs/sentence_transformer/usage/efficiency.html), 원본 모델 카드의 masked mean pooling/L2 normalization 예제.

모델 출력은 token embeddings이므로 Java에서 attention mask 평균과 L2 정규화를 직접 수행합니다. 영문 이름을 가진 파일 용어 검색에 사용하며 한국어 파일명/전문 도메인에 대한 품질은 보장하지 않습니다. 사전 설명은 원본 모델의 사실 확인 결과가 아닙니다.

## SHA-256

| 파일 | SHA-256 |
|---|---|
| `lib/flatlaf-3.6.1.jar` | `687be33e1e3eface1681fd194732d16e008126a47b6116b4301e7070c918c4c9` |
| `lib/jna-5.15.0.jar` | `a564158d28ab5127fc6a958028ed54279fe0999662c46425b6a3b09a2a52094d` |
| `lib/onnxruntime-1.24.3.jar` | `ca7664d1bec1527606629cdae0803beb124ef47cadd90e2f0201b092141ec107` |
| `models/model_quantized.onnx` | `afdb6f1a0e45b715d0bb9b11772f032c399babd23bfc31fed1c170afc848bdb1` |
| `models/vocab.txt` | `07eced375cec144d27c900241f3e339478dec958f92fddbc551f295c992038a3` |

의존성과 모델은 개발 단계에 내려받았습니다. 배포 프로그램에는 네트워크 다운로드 코드가 없습니다.
