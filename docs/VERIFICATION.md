# 실제 검증 기록

검증일: 2026-11-20. Windows x64, Microsoft OpenJDK 21.0.8+9-LTS. JDK 17 호환 바이트코드로 컴파일. Eclipse IDE 실행 및 다른 OS 실행은 미확인.

## 수행한 검증

| 검증 | 명령/방법 | 결과 |
|---|---|---|
| 전체 빌드 | `build.ps1 -Jdk <JDK> -Test` | `BUILD OK`, 실행 JAR 생성 |
| 핵심 파일 로직 | `filesense.CoreTest` | 34 checks PASS |
| 규칙·테이블 매핑 | `filesense.UiTest` | 확장자/폴더 규칙, 크기만으로 후보 판정 금지, 정렬+필터 후 정확한 다중 선택, JVM-local 드래그 형식 PASS |
| 실제 신경망 | `filesense.SemanticTest` | 토큰 ID/악센트/256 길이, 실제 ONNX CPU 추론, 모호/무관 문구 보류, 모델 누락/비호환 기본판 PASS |
| 독립 리뷰 회귀 검사 | `filesense.RegressionTest` | 네 가지 회귀 시나리오 RED 재현 후 GREEN. 하위/부모 경로 대소문자 변경 및 재시작, 취소/보호 이후 이전 승인 무효화, primary 누락+backup, 처리 중 EDT 조회 PASS |
| Windows 실제 휴지통 | `test-windows.ps1 -Jdk <JDK>` | 직접 만든 파일에 실제 Desktop.moveToTrash 성공. Shell 휴지통 목록에서 고유 시험 이름을 별도 확인 |
| 부분 성공 | WindowsIntegrationTest | 1개 실제 이동 + 1개 의도적 실패. 실패 항목만 대기 유지 |
| Windows 정션 | WindowsIntegrationTest | 최종/중간 정션 탐색·분류 차단, 대상 외부 fixture의 내용 유지 |
| 모델 라이브러리 없음 | JAR + JNA만 classpath에 넣고 `BasicModeTest` | 기본 탐색 동작, 모델 미사용 처리 PASS |
| 다른 경로 복사 및 오프라인 | 공백이 있는 새 경로에 JAR/lib/models/실습 데이터 복사, 다른 현재 디렉터리에서 `OfflineTest` 실행 | 첫 시작, 설정 저장, 보호/재시작 복원, 실제 파일명 의미 검색 PASS |
| 런처 시작 점검 | `run.ps1 -Check` | `STARTUP_OK files=8 trashSupported=true` |
| 정적 확인 | `rg`로 Java 한글 문자열, 네트워크 API, 삭제 호출 점검 | Java 코드/주석 한글 없음. production 네트워크 코드 없음. 실습 파일 처리에는 moveToTrash만 존재. StateStore의 deleteIfExists는 상태 임시 파일 정리 전용 |

핵심 검사에는 절대/드라이브/UNC/상위 이탈/ADS 차단, 폴더 대기 차단, 중복 등록, 보호 확인, 원본 유지, 취소, 동일 크기·동일 수정 시각에서 내용 변경, 사라진 파일, 승인 재사용 금지, 실패/미지원 대기 유지, 손상 상태 읽기 전용이 포함됩니다.

실제 OS가 반환한 휴지통 실패 사유 이상의 사용 프로세스/권한 원인은 추측하지 않았습니다. 테스트 대역으로 의도한 실패와 실제 Windows 이동을 분리했습니다. 테스트가 생성한 휴지통 항목은 휴지통에 남겨 두었고 휴지통 비우기를 실행하지 않았습니다.

## GUI 관찰 범위

- 실제 Windows 창, 한국어 레이아웃, 파일 목록, 우측 3개 분류 영역과 하단 상세 공간을 확인.
- 첫 실행 목적 선택 화면에서 확인을 누르고 정리 선호 화면까지 이동.
- 사용자가 Esc로 Computer Use를 중단. 이후 화면 입력/자동 조작을 중지했음.
- **GUI를 통한 전체 드래그→보호→최종 승인 흐름, 최종 수정본의 화면 재확인은 미완료**. 서비스·테이블·상태 로직을 자동 테스트한 것과 구분해야 함.
- 창 크기는 1360×900, 최소 1080×760. 첫 창에서 일부 기호가 시스템 글꼴에 따라 네모로 보이는 현상은 남아 있으며 분류 상태는 한국어 텍스트로도 표시됨.

## 오프라인 검증의 정확한 범위

Java 21 테스트 전용 SecurityManager로 소켓 연결/리스닝을 거부했고, 실제 localhost 연결 시도가 차단됨을 먼저 확인했습니다. 그 상태에서 새 복사본의 초기 상태와 로컬 ONNX 추론을 검증했습니다. OS의 네트워크 어댑터/보안 설정은 변경하지 않았습니다. 이는 JVM 소켓 차단 테스트이며 물리적 네트워크 분리나 native 라이브러리 수준의 패킷 감시는 아닙니다. SecurityManager 사용 중단 예정 경고가 발생했으며 이 테스트 장치는 배포 앱에 포함되지 않습니다. Java 24 이상에서는 이 테스트 방식 대신 외부 네트워크 격리가 필요합니다.

## 모델 측정값

INT8 모델 약 21.9 MiB, CPU intra-op 2 threads / inter-op 1. 모델 초기 로딩·사전 16개 벡터 생성 시간은 아래 개별 추론 시간에 포함되지 않습니다. 임계값은 작은 고정 시험 집합을 위한 초기 값이며 일반화된 정확도 평가가 아닙니다.

| 입력 | 1위 ID | 유사도 | 1·2위 차이 | 채택 |
|---|---|---:|---:|---|
| dynamic link library | library | 0.70833 | 0.52123 | 예 |
| renderer preferences | rendering | 0.77401 | 0.46991 | 예 |
| graphics display options | rendering | 0.53733 | 0.32693 | 예 |
| database records | database | 0.55612 | 0.36903 | 예 |
| purple elephant moon picnic | backup | 0.12276 | 0.03276 | 아니오 |
| data file | spreadsheet | 0.32758 | 0.02693 | 아니오 |
| xqzv pprrq | backup | 0.14038 | 0.02598 | 아니오 |
| settings/renderer_preferences_01.bin → settings renderer preferences | rendering | 0.76818 | 0.27914 | 예 |

개별 문구의 실제 CPU 시간과 상위 3개 후보는 `verification-logs/full-tests.txt`에 기록했습니다. 별도 경로 오프라인 파일명 시험은 2.47ms였습니다. 반복 실행에 따라 시간이 달라집니다. 숫자·해시형 문자열은 의미 정보 부족으로 추론 전에 보류합니다.

## 남은 확인/제한

- Eclipse에서 import/run 직접 확인, Windows 다른 PC/JDK 17/다양한 DPI의 GUI 검증.
- 전체 GUI 드래그 흐름과 보호 해제 확인창, 최종 취소/승인의 수동 시연.
- 실제 심볼릭 링크 생성은 별도 실기 검증하지 않았음. Windows 정션은 생성하여 검증.
- 실제 잠금 프로세스/권한 거부 상황, 대용량 수십만 파일 성능, 강제 종료 중 디스크 장애는 실기 재현하지 않았음.
- 경로 검사와 Desktop 호출 사이의 악의적인 동시 교체를 원자적으로 봉쇄하는 도구가 아님.
- 미리보기·중복 탐지·대량 스캔 취소는 후속 확장. 모델 변경은 앱 재시작 후 적용.
