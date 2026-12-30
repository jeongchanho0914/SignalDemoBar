# SignalDemoBar v3.2.1 (신호바 설정)

삼성 One UI 및 모든 Android 기기에서 유심이 없어도 상단바에 순정 스타일의 **5G / LTE** 신호 안테나를 표시하는 Android 앱 소스코드입니다.

## 주요 기능
- **100% 투명 One UI 6.1 스타일 상단바**: 우측 시스템 아이콘(`mobile`, `wifi`, `mute`, `volume`, `power_saver`)을 `icon_blacklist`로 숨긴 뒤, 배터리(%) 바로 왼쪽에 100% 투명한 순정 비율의 `[절전] [무음/진동] [Wi-Fi] [5G/LTE + 4칸 안테나]`를 렌더링합니다.
- **실시간 상태 연동**:
  - **배터리 자릿수 자동 보정**: `100%`(3자리) / `10~99%`(2자리) / `1~9%`(1자리)에 맞춰 가로 위치를 자동 보정해 겹치지 않습니다.
  - **와이파이 / 무음·진동 / 절전모드**: 상태 변경 즉시 아이콘이 붙거나 사라집니다.
  - **알림창 드래그 연동**: 상단 알림창을 내릴 때 100ms 부드러운 애니메이션으로 함께 이동합니다.
- **네트워크 & 신호 모드**:
  - `5G` / `LTE` 선택
  - **고정(1~4칸)** 또는 **자동 변동(범위·속도 설정)**
- **빠른 설정(Quick Settings) 타일** 지원

## 빌드 방법
1. `local.properties` 파일을 생성하고 Android SDK 경로를 지정합니다:
   ```properties
   sdk.dir=/path/to/android-sdk
   ```
2. Gradle로 빌드합니다 (JDK 17 이상, Android SDK 35 필요):
   ```bash
   ./gradlew assembleDebug
   # 또는 릴리즈 빌드 (keystore/signaldemobar.jks가 없으면 서명 설정은 자동 생략됨)
   ./gradlew assembleRelease
   ```

## 기기 설치 및 최초 1회 ADB 권한 설정
```bash
adb install -r SignalDemoBar-v3.2.1.apk
adb shell pm grant com.chanho.signaldemobar android.permission.WRITE_SECURE_SETTINGS
adb shell pm grant com.chanho.signaldemobar android.permission.DUMP
adb shell dumpsys deviceidle whitelist +com.chanho.signaldemobar
adb shell cmd appops set com.chanho.signaldemobar RUN_IN_BACKGROUND allow
adb shell cmd appops set com.chanho.signaldemobar RUN_ANY_IN_BACKGROUND allow
adb shell settings put secure enabled_accessibility_services "com.chanho.signaldemobar/com.chanho.signaldemobar.overlay.StatusBarOverlayService"
adb shell settings put secure accessibility_enabled 1
```
