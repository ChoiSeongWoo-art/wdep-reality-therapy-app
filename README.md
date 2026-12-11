# 현실치료 WDEP (안드로이드 앱)

현실치료의 WDEP(원하는 것 · 지금 하는 행동 · 자기평가 · 계획)로 하루를 점검하고, 취침 시간을 지키도록 돕는 개인용 안드로이드 앱입니다. 이 저장소는 1.5 버전의 소스 코드입니다.

- 패키지 이름: `com.sungwoo.wdep`
- 버전: 1.5 (versionCode 6)
- 언어: Kotlin, Jetpack Compose (Material 3)
- 최소 안드로이드: 13 (API 33), 타깃: API 36

## 기능

| 탭 | 하는 일 |
|---|---|
| 오늘 점검 | W·D·E·P를 차례로 쓰고, 계획을 SAMIC3 8개 기준으로 확인한 뒤 저장. 저장하기 전까지 쓰던 답은 휴대폰에 임시로 남아서, 탭을 옮기거나 앱을 닫아도 지워지지 않음. 단계마다 **Claude에게 물어보기** 버튼으로 쓴 내용을 Claude 앱에 보내 질문·지적을 받음 (API 키 없음, Claude 앱으로 넘기는 방식) |
| 수면 | 헬스 커넥트(삼성 헬스)에서 수면 기록을 읽어 7·14·30일 그래프로 표시. 하룻밤은 잠든 시각부터 깬 시각까지 한 막대로 그림. 목표 시각 전에 잠든 날 수, 삼성 헬스 내보내기 파일(zip/csv/json) 불러오기, 직접 입력 |
| 기록 | 최근 7일 계획 중 지킨 개수, 저장한 WDEP 점검 목록, 계획을 지켰는지 표시, 삭제 |
| 설정 | 취침·기상 시각, 반복 알림 간격(5/10/15분), 취침 시간에 막을 앱 고르기, 필요한 권한 확인, 취침 점검 미리 보기, 기록 백업 파일 만들기·불러오기 |

취침 시각이 되면 전체 화면 점검이 뜹니다. "지금 무엇을 하고 있나요?(D)"와 "도움이 되나요?(E)"에 답해야 닫을 수 있고, "조금 더 할게요"를 누르면 정한 간격마다 다시 울립니다. 접근성 권한을 켜면 취침 시간에 고른 앱을 열 때 막는 화면이 나옵니다.

## 파일 구성 (`app/src/main/java/com/sungwoo/wdep/`)

- `MainActivity.kt`: 네 개 탭 화면 (오늘 점검, 기록, 설정)
- `AskClaude.kt`: Claude 앱으로 보낼 점검 요청 문장 만들기
- `Store.kt`: 기록과 설정 저장 (휴대폰 안에만 저장)
- `Bedtime.kt`: 취침 알람, 알림, 재부팅 후 알람 다시 걸기
- `Guard.kt`: 취침 점검 화면, 앱 막기 화면, 접근성 서비스
- `Sleep.kt`, `SleepUi.kt`: 헬스 커넥트 수면 기록 읽기와 그래프
- `Importer.kt`: 삼성 헬스 내보내기 파일 읽기
- `app/src/test/`: 수면 기록 합치기, 파일 불러오기 테스트

## 빌드하는 방법

1. Android Studio(최신 버전)에서 이 폴더를 엽니다.
2. 처음 열 때 Android SDK 위치가 `local.properties`에 자동으로 만들어집니다. 이 파일은 올리지 않습니다.
3. 메뉴에서 **Build > Build App Bundle(s) / APK(s) > Build APK(s)** 를 누릅니다.
4. 테스트는 `./gradlew testReleaseUnitTest` 로 돌립니다.

## 서명 키 고정하기 (처음 한 번)

서명 키가 같아야 새 버전을 기존 앱 위에 업데이트로 설치할 수 있어요. 키를 한 번 만들어 두고 계속 같은 키를 쓰면 됩니다.

1. 프로젝트 폴더에서 아래 명령으로 키 파일을 만들어요. 비밀번호를 물으면 정해서 적어 두세요.
   ```
   keytool -genkeypair -v -keystore wdep-release.jks -alias wdep -keyalg RSA -keysize 2048 -validity 10000
   ```
   (Android Studio의 **Build > Generate Signed App Bundle or APK > Create new** 로 만들어도 돼요.)
2. `keystore.properties.example` 을 복사해 `keystore.properties` 로 이름을 바꾸고, 정한 비밀번호를 적어요.
3. 이제 release APK는 이 키로 서명돼요. `keystore.properties` 가 없으면 예전처럼 그 컴퓨터의 디버그 키로 서명돼요.
4. `wdep-release.jks` 와 `keystore.properties` 는 잃어버리면 다시 만들 수 없으니 USB나 개인 드라이브에 따로 보관하세요. 둘 다 `.gitignore` 에 들어 있어서 저장소에는 올라가지 않아요.

## 알아 둘 점

- 처음 이 소스로 만든 APK는 휴대폰에 깔린 기존 1.4와 서명이 달라서 업데이트로 설치되지 않아요. 순서는 이렇게 하면 기록을 지킬 수 있어요.
  1. 이 버전을 깔 수 있게 되면, 그 전에 기존 1.4에서는 백업 기능이 없으니 기록을 화면으로 옮겨 적거나 캡처해 두세요.
  2. 1.5부터는 **설정 > 기록 백업 > 백업 파일 만들기** 로 파일을 만들어 두고, 앱을 다시 깐 뒤 **백업 불러오기** 로 되살릴 수 있어요.
- 서명 키(`*.keystore`, `*.jks`)와 `local.properties`, `keystore.properties` 는 `.gitignore`로 저장소에서 빼 두었습니다.
