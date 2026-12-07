# 체험로그 iPhone 테스트 버전

SwiftUI로 만든 체험로그의 최소 설치 대상은 iOS·iPadOS 17이다. GitHub Actions에서 macOS 빌드를 실행하고, Apple 개발자 서명이 준비되면 TestFlight로 검증자에게 배포할 수 있다.

## Android · iOS QA

Android 0.1.115(Play 버전 코드 116)는 오늘 표시와 팝업 모서리를 통일했다. iOS 예약 문자와 일정 편집에는 오늘 표시를 갖춘 달력과 갱신된 예약 시간 선택 UI가 반영됐다.

날짜 스와이프, 예약 문자 복사와 시스템 문자 작성 연결, 슈퍼멤버스 마감일 자동 계산을 두 플랫폼에 적용했다. 예약 문자는 작성 화면에서 수신번호와 본문을 채우며 사용자가 직접 발송한다. Android 카카오톡 알림 수집은 일시 중지했다. [기능 명세](docs/기능서.md) · [QA 기록](docs/activity-log-qa.md)

## 적용 범위

- 월별 캘린더, 선택 날짜의 마감·방문 목록, 내일 방문 안내
- 확인대기와 완료목록, 일정 등록·편집, 스와이프 삭제 확인
- 지역명, 업체명, 제공방식, 캠페인 플랫폼, 콘텐츠 유형, 방문·마감일, 비고
- 업체명만으로 네이버 지도 웹 검색. 배송·재택 일정에서는 지도 숨김
- 텍스트 붙여넣기 및 사진 선택을 통한 캡처 가져오기. Apple Vision으로 기기에서 문자를 읽고 사용자가 검토할 초안 생성
- 기기 내부 일정 저장, 설정에서 사용자 동의를 받은 뒤 방문 1시간 전 로컬 알림

캡처 한 장을 iOS 공유 메뉴에서 체험로그 확인대기로 보낼 수 있다. 이번 소스에는 예약 문자 복사, 플랫폼 옵션 관리, 확인대기 제공방식 필터, 재택과 배송 마감일 등록, 완료목록 월간·연간 조회 및 CSV·PDF 저장을 추가했다. macOS 빌드와 실기기 검증은 대기 중이다. [iOS 기능 대조 및 구현 현황](docs/iOS-기능-현황.md)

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

현재 Windows 환경에서 소스를 작성했다. macOS 컴파일, 배포 서명, TestFlight 업로드 및 iPhone 검증은 아직 실행하지 않았다.
