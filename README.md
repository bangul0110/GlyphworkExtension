# GlyphworkExtension

Minecraft 26.3의 바닐라 Dialog와 Glyphwork Scene을 사용하는 CanvasMC 서버 플러그인 및 Fabric 클라이언트 모드입니다. Canvas용 Glyphwork 포크를 제공합니다. 모드가 있는 플레이어는 기능 협상 후 버튼 호버·누름 효과, 우클릭·가운데 클릭, 요소 색상 부분 갱신을 사용할 수 있습니다. 모드 미설치 플레이어에게는 같은 Scene이 기존 Glyphwork 경로로 열립니다.

## 빌드

1. JDK 25를 준비하고 `JAVA_HOME`을 설정합니다.
2. 공식 [Glyphwork v1.6.0 릴리스](https://github.com/flyingfinger1/Glyphwork/releases/tag/v1.6.0)의 API JAR를 `libs/glyphwork-api-1.6.0.jar`에 둡니다.
3. Windows에서는 `.\gradlew.bat build`, macOS 및 Linux에서는 `./gradlew build`를 실행합니다.

| 모듈 | 산출물과 의존성 |
| --- | --- |
| `common` | 플랫폼 의존성이 없는 바이너리 프로토콜, 기능 비트, 세션 및 요소 데이터 |
| `server` | `server/build/libs/GlyphworkExtension-server-*.jar`. 서버의 Glyphwork 서비스에 의존하며, 자체 JAR에는 공통 코드와 Kotlin 런타임을 포함합니다. |
| `client` | `client/build/libs/GlyphworkExtension-client-*.jar`. Fabric Loader 0.19.5, Fabric API 0.168.0+26.3, Fabric Language Kotlin 1.14.4+kotlin.2.5.0으로 빌드합니다. |

## 실행 및 테스트

1. [Glyphwork 포크](glyphwork-fork/README.md)를 빌드합니다. Canvas 26.3 #993의 `plugins`에 포크와 확장 서버 JAR를 넣습니다. 두 Glyphwork JAR가 동시에 들어가지 않도록 공식 플러그인 대신 포크를 사용합니다.
2. Glyphwork 설정에서 플레이어가 접속할 수 있는 팩 URL을 지정합니다. 같은 서버에 26.3 바닐라 클라이언트와 표에 적힌 Fabric 구성의 클라이언트로 접속합니다.
3. `glyphworkext.test` 권한으로 아래 명령을 실행합니다.

| 명령 | 확인할 동작 |
| --- | --- |
| `/glyphworkext test` | 두 클라이언트에 같은 Glyphwork Scene이 열리고 기본 좌클릭 메시지가 한 번 표시됩니다. |
| `/glyphworkext animation` | Fabric에서 버튼 호버 시 색상이 변하고 좌클릭 직후 짧게 어두워집니다. |
| `/glyphworkext input` | Fabric에서 우클릭과 가운데 클릭이 각각 다른 메시지를 보냅니다. |
| `/glyphworkext state` | 버튼을 눌러 서버의 토글 값을 바꾸고 색상을 확인합니다. 일반 Glyphwork 체크박스로 기존 액션과 전체 redraw도 확인할 수 있습니다. |
| `/glyphworkext update` | Fabric에서는 이미 열린 버튼 색상만 갱신합니다. 바닐라에서는 Glyphwork redraw 경로를 사용합니다. |
| `/glyphworkext status`, `/glyphworkext debug` | 팩 상태와 협상된 기능을 확인합니다. `debug`는 현재 확장 세션과 revision도 표시합니다. |

## Kotlin API

Bukkit 서비스에서 `DialogExtensions`를 가져와 플레이어의 EntityScheduler에서 호출합니다. 확장에 등록할 기존 Glyphwork 요소를 같은 `Scene.Builder`에 추가합니다. 게임 로직 권한과 서버 상태는 이벤트 핸들러에서 검증합니다.

```kotlin
val extensions = Bukkit.getServicesManager().load(DialogExtensions::class.java) ?: return
val button = Button.of(8, 24, 96, 16).text("Settings")
val scene = Scene.builder("example:settings", 160, 56).background().add(button)
val session = extensions.open(player, scene, Component.text("Settings")) {
    element("settings", button) {
        hoverColor(0x8ee6ff)
        onRightClick { it.sendMessage("Settings right click") }
    }
}
session.update("settings") { color(0x74ff9a) }
```

`Player.supports(DialogFeature.PARTIAL_UPDATE)`로 협상 상태를 조회할 수 있습니다. 색상의 바닐라 대체 동작이 필요하면 `update` 안에서 `fallback`으로 원래 Scene 값을 바꾸면 됩니다.

구현 범위와 실제 검증 현황은 [아키텍처 분석](docs/architecture-analysis.md)을 참고하세요.
