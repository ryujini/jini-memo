# 지니메모 (JiniMemo)

안드로이드 네이티브 메모 앱. 폰에 먼저 저장하고, Google 계정으로 로그인하면 **내 Google 드라이브의 앱 전용 폴더(`appDataFolder`)** 에 자동으로 동기화되어 다른 폰에서도 같은 메모를 볼 수 있습니다.

- 패키지: `com.jinisoft.jinimemo`
- 기술: Kotlin · Jetpack Compose · Material 3 · SQLite(로컬) · Google Drive REST v3 · Firebase Authentication(로그인 확인용)
- 최소 지원: Android 8.0 (API 26)

## 화면과 기능

- **오른쪽(메인)**: 메모 제목과 본문 편집, 자동 저장(입력 후 0.4초), 새 메모, 삭제
- **왼쪽 플로팅 목록**: 화면 위에 카드처럼 떠 있는 메모 목록
  - 목록 안의 **검색창**에서 제목·본문 글자로 바로 걸러 보기
  - 목록이 떠 있을 때 **오른쪽 메모 영역을 누르면 목록이 닫힘**
  - 왼쪽 위 **목록 아이콘**을 누르면 다시 열림
- **설정(톱니바퀴)**: Google 로그인/로그아웃, 드라이브 다시 연결, 동기화 상태, 앱 정보

## 저장과 동기화 방식

- 로그인하지 않으면 메모는 **폰 내부 SQLite(`jinimemo.db`)** 에만 저장됩니다.
- 로그인하면 드라이브의 앱 전용 폴더에 `jinimemo_notes.json` 파일 하나로 저장합니다.
  - 이 폴더는 지니메모만 볼 수 있고, 사용자의 다른 드라이브 파일은 건드리지 않습니다.
  - **개발자 서버에는 메모가 저장되지 않습니다.** Firebase Authentication 은 로그인한 계정을 확인하는 데만 쓰입니다.
- 여러 폰을 함께 쓸 때
  - 메모마다 마지막으로 고친 시각(`updatedAt`)을 비교해 **더 최근에 고친 쪽**이 남습니다.
  - 삭제는 `deleted: true` 로 남겨 두어 다른 폰에도 삭제가 전달됩니다.
  - 로그인 직후 한 번 합치고, 이후 20초마다 드라이브를 확인합니다. 앱으로 돌아올 때도 확인합니다.

## 권한

- `INTERNET`, `ACCESS_NETWORK_STATE` 만 사용합니다.
- Google 로그인: `openid`, `email`
- 드라이브: `https://www.googleapis.com/auth/drive.appdata` (앱이 만든 파일만 접근)

## 빌드

```sh
export ANDROID_HOME=/path/to/android-sdk
gradle assembleRelease      # 또는 ./gradlew assembleRelease
gradle testDebugUnitTest    # 단위 테스트 32개
```

릴리스 서명은 환경변수로 키스토어를 넘깁니다.

```sh
export SIGNING_KEY_FILE=/path/to/jini-memo-release.jks
export SIGNING_STORE_PASS=...
export SIGNING_ALIAS=jinimemo
export SIGNING_KEY_PASS=...
gradle assembleRelease
```

`app/google-services.json` 은 Firebase `jinimemo` 프로젝트의 Android 앱(`com.jinisoft.jinimemo`) 설정입니다.
