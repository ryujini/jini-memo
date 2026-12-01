# 지니메모 (JiniMemo) v1.1.0

안드로이드 네이티브 메모 앱. 글도 손글씨도 사진도 한 메모에 담고, 폰에 먼저 저장한 뒤 Google 계정으로 로그인하면 **내 Google 드라이브의 앱 전용 폴더(`appDataFolder`)** 에 자동으로 동기화됩니다.

- 패키지: `com.jinisoft.jinimemo`
- 버전: **1.1.0** (`versionCode 2`)
- 기술: Kotlin · Jetpack Compose · Material 3 · SQLite(로컬) · Google Drive REST v3 · Firebase Authentication(로그인 확인용)
- 최소 지원: Android 8.0 (API 26)
- APK: 약 50MB (arm64-v8a, armeabi-v7a). 온디바이스 AI 모델은 앱에 넣지 않고 필요할 때 따로 내려받습니다.

## 화면과 기능

### 메모와 목록 (v1.0.0부터)
- **오른쪽(메인)**: 메모 제목과 본문 편집, 자동 저장(입력 후 0.4초), 새 메모, 삭제
- **왼쪽 플로팅 목록**: 화면 위에 카드처럼 떠 있는 메모 목록
  - 목록 안의 **검색창**에서 제목·본문·손글씨/사진에서 읽은 글자로 바로 걸러 보기
  - 목록이 떠 있을 때 **오른쪽 메모 영역을 누르면 목록이 닫힘**
  - 왼쪽 위 **목록 아이콘**을 누르면 다시 열림

### 1. 손글씨 메모 + 하단 툴바 (v1.1.0)
- 편집 화면의 **글 / 손글씨** 전환 단추로 손글씨 판을 엽니다.
- 아래쪽 툴바에서 **✏️ 펜, 🖍 형광펜, ⭕ 올가미, 🧽 지우개**, 펜 색(갈색·파랑·빨강·초록·형광), 굵기(3단계), **되돌리기 / 전체 지우기**를 씁니다.
- 획은 Jetpack Compose `Canvas` 로 그리고, 벡터 스트로크(점 목록 + 색 + 굵기)로 저장합니다. 손글씨도 본문과 함께 `jinimemo_notes.json` 에 들어가 다른 폰에서 그대로 보입니다.
- 좌표는 화면 픽셀이 아니라 **dp** 로 저장해 기기 화면 크기가 달라도 비슷한 자리에 그려집니다.

### 2. 올가미 → 텍스트 변환 + 클립보드 복사
- 올가미로 손글씨를 둘러싸면 고른 획이 강조되고 **'텍스트로 변환'** 단추가 뜹니다.
- 변환 결과 창에서 **클립보드에 복사**(Android `ClipboardManager`)와 **본문에 넣기**를 할 수 있습니다.

### 3. 손글씨·사진 글자까지 검색
- 손글씨를 그리다 2.2초 멈추면 글자를 읽어 메모의 `ocrText` 에 저장합니다(설정의 AI 모델에 따라 ML Kit 또는 Gemini).
- 사진을 붙이면 사진 속 글자를 읽어 `imageText` 에 저장합니다.
- 목록 검색은 제목·본문·`ocrText`·`imageText` 를 모두 봅니다.

### 4. 목록 꾹 눌러 암호 잠금
- 목록 항목을 **길게 누르면** 메뉴가 뜹니다: `AI 본문 요약`, `암호 잠금`/`암호 잠금 해제`, `삭제`.
- 암호는 4~8자리 숫자. PIN 원문 대신 **소금(salt) + SHA-256 반복 해시**만 저장합니다.
- 잠긴 메모는 목록에 **🔒 아이콘**이 붙고 미리보기가 가려지며, 열 때 암호 확인창이 뜹니다.

### 5. 목록 꾹 눌러 AI 본문 요약
- 같은 메뉴의 `AI 본문 요약` 은 본문 + 손글씨/사진에서 읽은 글자를 현재 설정된 AI 모델로 요약합니다.
- 결과는 팝업으로 보여 주고, **'본문에 적용'** 을 누르면 그 메모의 본문이 요약으로 바뀌어 저장됩니다.

### 6. 본문 상단 TTS 아이콘
- 편집 화면 위쪽 **🔊 아이콘**으로 메모를 읽어 줍니다. 다시 누르면 멈춥니다.
- 먼저 **Microsoft Edge 신경망 음성 `ko-KR-SunHiNeural`** 로 읽고(WebSocket 으로 MP3 를 받아 재생), 8초 안에 받지 못하거나 네트워크가 없으면 **기기 TTS** 로 넘어갑니다.

### 7. 설정: AI 모델 3종 + 테마 3종
**AI 모델**
1. **기본** — API 키·모델 다운로드 없이 바로 동작. 요약은 앱 안의 한국어 추출 요약(자주 나오는 낱말 기준 중요 문장 선택), 손글씨는 ML Kit Digital Ink, TTS 는 위 신경망 음성/기기 음성.
2. **온디바이스** — MediaPipe LLM Inference 로 폰 안에서만 요약. 모델은 앱에 넣지 않고 설정에서 내려받습니다(기본 **Qwen2.5-0.5B Instruct q8, 약 550MB**). 폰에 있는 다른 `.task` 파일을 골라 쓸 수도 있습니다.
3. **제미나이 API** — Gemini API 키를 넣으면 `gemini-2.5-flash` 로 더 자연스러운 요약과 손글씨·사진 글자 인식을 합니다. 키는 폰(SharedPreferences)에만 저장하고 개발자 서버로 보내지 않습니다.

**테마** — **기본**(밝은 화면), **다크**, **종이**(따뜻한 크림색 바탕 + 옅은 공책 줄). 고르면 앱 전체에 바로 적용되고 다음 실행에도 유지됩니다.

### 8. 설정: 최신 버전 확인
- `api.github.com/repos/ryujini/jini-memo/releases/latest` 를 읽어 지금 버전(`BuildConfig.VERSION_NAME`)과 비교합니다.
- 최신이면 "지금이 최신 버전입니다", 새 버전이면 버전과 함께 **업데이트 받기**(Android `DownloadManager` 로 APK 다운로드, 완료 알림을 누르면 설치 화면)와 **릴리스 페이지** 단추를 보여 줍니다. 앱이 직접 설치하지 않아 설치 권한이 필요 없습니다.

## 저장과 동기화 방식

- 로그인하지 않으면 메모는 **폰 내부 SQLite(`jinimemo.db`)** 에만 저장됩니다. (v1.1.0에서 손글씨·사진·잠금 칸이 늘어 DB 버전 1 → 2, 기존 메모는 그대로 두고 칸만 추가)
- 로그인하면 드라이브의 앱 전용 폴더에 `jinimemo_notes.json` 파일 하나로 저장합니다.
  - 이 폴더는 지니메모만 볼 수 있고, 사용자의 다른 드라이브 파일은 건드리지 않습니다.
  - **개발자 서버에는 메모가 저장되지 않습니다.** Firebase Authentication 은 로그인한 계정을 확인하는 데만 쓰입니다.
- 여러 폰을 함께 쓸 때
  - 메모마다 마지막으로 고친 시각(`updatedAt`)을 비교해 **더 최근에 고친 쪽**이 남습니다.
  - 삭제는 `deleted: true` 로 남겨 두어 다른 폰에도 삭제가 전달됩니다.
  - 로그인 직후 한 번 합치고, 이후 20초마다 드라이브를 확인합니다. 앱으로 돌아올 때도 확인합니다.

## 권한

- `INTERNET`, `ACCESS_NETWORK_STATE`
- `WRITE_EXTERNAL_STORAGE` (Android 9 이하에서만, 새 버전 APK 를 다운로드 폴더에 받을 때)
- Google 로그인: `openid`, `email`
- 드라이브: `https://www.googleapis.com/auth/drive.appdata` (앱이 만든 파일만 접근)
- 사진은 안드로이드 기본 사진 선택기로 골라 저장소 전체 권한이 필요 없습니다.

## 빌드

```sh
export ANDROID_HOME=/path/to/android-sdk
gradle assembleRelease      # 또는 ./gradlew assembleRelease
gradle testDebugUnitTest    # 단위 테스트 65개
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
릴리스 키의 SHA-1(`5F:CA:7C:24:4D:FB:E6:82:10:AA:12:8D:BA:D4:48:C7:08:6E:90:4A`)이 Firebase 에 등록되어 있어, 다른 키로 서명하면 구글 로그인이 동작하지 않습니다.

## 참고

- 암호 잠금은 앱 화면에서의 잠금입니다. 메모 내용은 드라이브의 앱 전용 폴더에 그대로 저장되며, PIN 은 해시로만 저장되어 파일을 열어도 PIN 을 알 수 없습니다.
- 온디바이스 모델과 Gemini API 는 기기 성능·네트워크·무료 한도에 따라 느리거나 실패할 수 있어, 실패하면 안내 문구를 보여 줍니다.
- 손글씨 자동 인식은 처음 한 번 한국어 모델(수 MB)을 내려받습니다.
