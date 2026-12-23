# 체험로그

체험단 방문 일정과 리뷰 마감일을 관리하는 Android·iOS 앱이다.

## 배포 현황 · 2026년 12월 23일

**Android 0.1.119 (120)**를 Google Play 내부 테스터에게 배포했다. [배포 및 검증 기록](docs/activity-log-qa.md)

| 구분 | 패키지 | 버전 |
| --- | --- | --- |
| Google Play 내부 테스트 | `com.experience_log` | 0.1.119 (120) |
| S22 로컬 테스트 소스 | `kr.cheheom.calendar` | 0.1.120-s22 (121) |
| iOS · iPadOS 소스 | `kr.cheheom.calendar.ios` (기본값) | 0.1.120 |

0.1.120에서는 Android와 iOS 캘린더 상단에 **내일 방문 건수와 날짜**를 한 줄로 표시한다. 흔들리는 종이나 문구를 누르면 내일로 이동하고, × → **24시간 닫기**를 누르면 배너가 숨겨진다. 24시간이 지난 시점에 내일 방문 일정이 있으면 다시 표시한다. 방문 1시간 전 알림은 유지한다.

120번에서는 완료목록의 휴지통을 제목 줄에서 메인 일정과 같은 하단 버튼 줄로 옮겼다. 왼쪽으로 밀면 완료 취소 버튼만 좁아지고 업체명과 날짜는 고정된다.

Android는 API 30 이상을 지원하며 대상은 API 36이다. JDK 17, Gradle 8.13, Android SDK 36 환경에서 `android` 디렉터리의 `gradle bundleRelease`로 AAB를 빌드한다. Play 업로드용 서명 키와 비밀번호는 저장소 외부에서 관리한다.

[기능서](docs/기능서.md) · [QA 기록](docs/activity-log-qa.md) · [S22 검증 방법](docs/s22-validation.md)

## iOS · iPadOS 17 이상

## 적용 범위

- 월별 캘린더, 선택 날짜의 마감·방문 목록, 상단의 1일 전 방문 배너와 24시간 닫기
- 확인대기와 완료목록, 일정 등록·편집, 스와이프 삭제 확인
- 지역명, 업체명, 제공방식, 캠페인 플랫폼, 콘텐츠 유형, 방문·마감일, 비고
- 업체명만으로 네이버 지도 웹 검색. 배송·재택 일정에서는 지도 숨김
- 텍스트 붙여넣기 및 사진 선택을 통한 캡처 가져오기. Apple Vision으로 기기에서 문자를 읽고 사용자가 검토할 초안 생성
- 기기 내부 일정 저장, 설정에서 사용자 동의를 받은 뒤 방문 1시간 전 로컬 알림

캡처 한 장을 공유 메뉴에서 확인대기로 보낼 수 있다. 일정 파일을 읽지 못하면 기존 데이터를 보호하기 위해 저장과 공유 캡처 가져오기를 중단한다. [iOS 기능 현황](docs/iOS-기능-현황.md)

## GitHub Actions에서 빌드

1. 프로젝트를 사용할 GitHub 저장소에 올린다. 저장소에 올리는 파일에는 개발자 계정 암호, 인증서, 개인 키가 없어야 한다.
2. Actions에서 **ExperienceLog iOS**를 실행한다. 기본 실행은 iOS 시뮬레이터용으로 컴파일하고, 성공하면 실행 결과의 Artifacts에서 시뮬레이터용 ZIP을 받을 수 있다. iPhone·iPad에 설치할 때는 아래 TestFlight 절차를 사용한다.
3. Apple Developer에서 앱의 고유 Bundle ID를 등록하고 같은 ID를 App Store Connect 앱 레코드에 설정한다.
4. Apple Developer에서 앱과 확장의 ID(`IOS_BUNDLE_ID` 및 `IOS_BUNDLE_ID.share`)에 동일한 App Groups 권한을 부여한다. GitHub Actions 변수에 `APPLE_TEAM_ID`, `IOS_BUNDLE_ID`, `IOS_APP_GROUP`을 설정하고, Secrets에 App Store Connect 팀 API 키 `ASC_KEY_ID`, `ASC_ISSUER_ID`, `ASC_PRIVATE_KEY`를 등록한다.
5. 워크플로를 수동 실행하며 **Sign and upload to TestFlight**를 체크한다. Apple에서 빌드 처리가 끝나면 App Store Connect의 TestFlight에서 테스터에게 할당하고, iPhone의 TestFlight 앱으로 설치한다.

소스를 함께 검증하는 사람은 GitHub 저장소의 협업자로 초대한다. 앱만 검증하는 사람은 App Store Connect에서 TestFlight 테스터로 초대한다. 외부 테스터 배포에는 베타 앱 검토가 필요할 수 있다.

## 실기기 검증

| 항목 | 확인 |
| --- | --- |
| 등록 | 방문일과 마감일을 저장하고 캘린더 및 확인대기 이동 확인 |
| 지도 | 지역명이 검색어에 붙지 않는지, 배송에서 버튼이 숨겨지는지 확인 |
| 중복 | 동일 방문 날짜와 시각으로 두 번 저장할 때 안내 확인 |
| 사진 | 한글 캡처를 선택하고 OCR 텍스트와 마감일을 비교 |
| 캡처 공유 | 서명된 앱에서 사진 한 장을 공유하고, 앱 복귀 후 확인대기 초안이 한 건 생기는지 확인 |
| 화면 | 다크 모드와 저전력 모드에서 카드의 글자 대비, 일정 한 건일 때 마지막 카드의 하단 여백 확인 |
| 알림 | 설정에서 동의 전·후를 비교하고 방문 1시간 전 동작 확인 |
| 삭제·완료 | 삭제 확인, 완료 후 캘린더에서 제외되는지 확인 |

[GitHub Actions](https://github.com/seonDayYoon/activity-log/actions/runs/51284532614)에서 iOS 0.1.120의 일정 계산과 24시간 닫기 자동 검사, 시뮬레이터용 앱 빌드를 통과했다. 이번 버전의 TestFlight 업로드와 iPhone 실기기 검증은 진행하지 않았다.
