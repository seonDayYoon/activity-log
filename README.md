# 체험로그 iPhone 테스트 버전

SwiftUI로 만든 체험로그의 최소 설치 대상은 iOS·iPadOS 17이다. GitHub Actions에서 macOS 빌드를 실행하고, Apple 개발자 서명이 준비되면 TestFlight로 검증자에게 배포할 수 있다.

## 적용 범위

- 월별 캘린더, 선택 날짜의 마감·방문 목록, 내일 방문 안내
- 확인대기와 완료목록, 일정 등록·편집, 스와이프 삭제 확인
- 지역명, 업체명, 제공방식, 캠페인 플랫폼, 콘텐츠 유형, 방문·마감일, 비고
- 업체명만으로 네이버 지도 웹 검색. 배송 일정에서는 지도 숨김
- 텍스트 붙여넣기 및 사진 선택을 통한 캡처 가져오기. Apple Vision으로 기기에서 문자를 읽고 사용자가 검토할 초안 생성
- 기기 내부 일정 저장, 설정에서 사용자 동의를 받은 뒤 방문 1시간 전 로컬 알림

Android 알림 리스너, 플로팅 캡처, 공유 확장, 완료목록 파일 내보내기, Android 일정 이전, 원본 이미지 첨부는 이 버전의 범위 밖이다. 분석은 지원하는 날짜 형식과 일부 제목·플랫폼 패턴을 기준으로 한다. OCR 결과와 자동 입력 값은 확인대기에서 수정할 수 있다.

## GitHub Actions에서 빌드

1. 프로젝트를 사용할 GitHub 저장소에 올린다. 저장소에 올리는 파일에는 개발자 계정 암호, 인증서, 개인 키가 없어야 한다.
2. Actions에서 **ExperienceLog iOS**를 실행한다. 기본 실행은 iOS 시뮬레이터용으로 컴파일하고, 성공하면 실행 결과의 Artifacts에서 시뮬레이터용 ZIP을 받을 수 있다. iPhone·iPad에 설치할 때는 아래 TestFlight 절차를 사용한다.
3. Apple Developer에서 앱의 고유 Bundle ID를 등록하고 같은 ID를 App Store Connect 앱 레코드에 설정한다.
4. GitHub 저장소의 Actions 변수에 `APPLE_TEAM_ID`, `IOS_BUNDLE_ID`를 설정한다. Actions Secrets에 App Store Connect의 팀 API 키 정보 `ASC_KEY_ID`, `ASC_ISSUER_ID`, `ASC_PRIVATE_KEY`를 등록한다. API 키는 업로드와 자동 서명에 필요한 권한이 있어야 한다.
5. 워크플로를 수동 실행하며 **Sign and upload to TestFlight**를 체크한다. Apple에서 빌드 처리가 끝나면 App Store Connect의 TestFlight에서 테스터에게 할당하고, iPhone의 TestFlight 앱으로 설치한다.

소스를 함께 검증하는 사람은 GitHub 비공개 저장소의 협업자로 초대한다. 앱만 검증하는 사람은 App Store Connect에서 TestFlight 테스터로 초대한다. 외부 테스터 배포에는 베타 앱 검토가 필요할 수 있다.

## 실기기 검증

| 항목 | 확인 |
| --- | --- |
| 등록 | 방문일과 마감일을 저장하고 캘린더 및 확인대기 이동 확인 |
| 지도 | 지역명이 검색어에 붙지 않는지, 배송에서 버튼이 숨겨지는지 확인 |
| 중복 | 동일 방문 날짜와 시각으로 두 번 저장할 때 안내 확인 |
| 사진 | 한글 캡처를 선택하고 OCR 텍스트와 마감일을 비교 |
| 알림 | 설정에서 동의 전·후를 비교하고 방문 1시간 전 동작 확인 |
| 삭제·완료 | 삭제 확인, 완료 후 캘린더에서 제외되는지 확인 |

현재 Windows 환경에서 소스를 작성했다. macOS 컴파일, 배포 서명, TestFlight 업로드 및 iPhone 검증은 아직 실행하지 않았다.
