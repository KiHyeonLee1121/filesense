# 출처와 재배포 조건

| 항목 | 고정 버전/출처 | 라이선스 및 포함 파일 |
|---|---|---|
| ONNX Runtime Java | 1.20.0, [Maven Central](https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime/1.20.0/), [공식 Java 안내](https://onnxruntime.ai/docs/get-started/with-java.html) | MIT. `licenses/ONNX-Runtime-MIT.txt`; 배포 JAR에서 추출한 `ONNX-Runtime-ThirdPartyNotices.txt` 포함. CPU native 라이브러리는 원본 JAR 내부에 있음. |
| JNA | 5.15.0, [Maven Central](https://repo.maven.apache.org/maven2/net/java/dev/jna/jna/5.15.0/), [공식 라이선스](https://github.com/java-native-access/jna/blob/5.15.0/LICENSE) | Apache-2.0 또는 LGPL-2.1 중 Apache-2.0 선택. `JNA-LICENSE.txt`, `Apache-2.0.txt` 포함. 원본 JAR 유지. |
| all-MiniLM-L6-v2 | [Sentence Transformers 모델 카드](https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2) | Apache-2.0. 원본 모델 카드 `MiniLM-model-card.md`와 Apache-2.0 전문 포함. |
| MiniLM ONNX INT8 및 vocab | [Xenova 변환본](https://huggingface.co/Xenova/all-MiniLM-L6-v2/tree/751bff37182d3f1213fa05d7196b954e230abad9), revision `751bff37182d3f1213fa05d7196b954e230abad9` | Apache-2.0. 변환본 모델 카드 `Xenova-model-card.md` 포함. 가중치는 변경하지 않음. |
| Java/Swing | [Oracle Desktop API](https://docs.oracle.com/en/java/javase/17/docs/api/java.desktop/java/awt/Desktop.html) | 이 프로젝트는 JDK/JRE를 재배포하지 않음. 기존 Java 런타임 사용. |
| UI/사전/예제 데이터 | 이 작업에서 새로 작성 | 외부 이미지·아이콘·실제 사용자 파일 없음. 텍스트 기호와 시스템 글꼴 사용. |

의미 검색과 pooling 참고: [Sentence Transformers 의미 검색](https://www.sbert.net/examples/sentence_transformer/applications/semantic-search/README.html), [ONNX 실행 안내](https://sbert.net/docs/sentence_transformer/usage/efficiency.html), 원본 모델 카드의 masked mean pooling/L2 normalization 예제.

모델 출력은 token embeddings이므로 Java에서 attention mask 평균과 L2 정규화를 직접 수행합니다. 영문 이름을 가진 파일 용어 검색에 사용하며 한국어 파일명/전문 도메인에 대한 품질은 보장하지 않습니다. 사전 설명은 원본 모델의 사실 확인 결과가 아닙니다.

## SHA-256

| 파일 | SHA-256 |
|---|---|
| `lib/jna-5.15.0.jar` | `a564158d28ab5127fc6a958028ed54279fe0999662c46425b6a3b09a2a52094d` |
| `lib/onnxruntime-1.20.0.jar` | `c46608681692b3693914defb42fa3119ad7cb6146870581ece247e0ed5793fe8` |
| `models/model_quantized.onnx` | `afdb6f1a0e45b715d0bb9b11772f032c399babd23bfc31fed1c170afc848bdb1` |
| `models/vocab.txt` | `07eced375cec144d27c900241f3e339478dec958f92fddbc551f295c992038a3` |

의존성과 모델은 개발 단계에 내려받았습니다. 배포 프로그램에는 네트워크 다운로드 코드가 없습니다.
