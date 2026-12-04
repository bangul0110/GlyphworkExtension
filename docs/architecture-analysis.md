# GlyphworkExtension 아키텍처 분석

검토 기준은 Glyphwork v1.6.0, Minecraft Java Edition 26.3, Canvas 26.3 #993입니다.

## Glyphwork 렌더링

| 항목 | 확인한 구현 |
| --- | --- |
| Scene API | `Glyphwork.get()`은 Bukkit 서비스 레지스트리에서 API 구현을 가져옵니다. `Scene.builder(id, width, height)`가 요소 목록을 조립하고, `Glyphwork.open(Player, Scene)`이 플레이어 세션을 엽니다. `Button`과 `Label`은 `de.flyingfinger.glyphwork.api`에 있습니다. |
| 요소와 순서 | `SceneRenderer.elements`가 순서대로 `Element`를 순회하며 루트 요소의 내부 경로에 `scene.id() + "#" + i`를 사용합니다. 탭, 스크롤 및 섹션은 자식 순회, 위치 보정과 가시성 판단을 추가합니다. 목록 순번은 구성 변경에 따라 달라지므로 공개 요소 ID는 DSL에서 명시해야 합니다. |
| 비트맵 폰트 | 리소스팩 빌드 중 `GlyphAllocator`와 시트가 글리프를 할당합니다. `ShiftFonts`의 `glyphwork:y<N>`이 프레임 수직 위치를, `glyphwork:t0..8`이 일반 글자의 줄 내 수직 위치를 나타냅니다. `SpaceFont`의 양수·음수 advance 조합으로 X 위치를 맞춥니다. |
| 본문 조립 | `LineBuilder.Line.draw`는 같은 폰트, 색상, 클릭, 호버, 그림자와 장식의 연속 문자열을 합칩니다. `LineBuilder.build`는 각 줄의 너비를 맞추고 클릭에 필요한 높이를 빈 줄로 확보합니다. 이 출력에서 시각적으로 같은 글리프의 원본 요소 경계는 복원할 수 없습니다. |
| 클릭 처리 | `SceneRenderer.Binder`가 바인딩한 Adventure 클릭 콜백을 프레임과 hitbox 글리프에 기록합니다. `SceneRenderer.hitbox`는 이벤트가 있는 영역을 투명한 8×8 글리프로 채웁니다. 같은 위치의 우선순위는 렌더러의 순서와 바닐라 선택 결과를 따라야 합니다. |
| 전송과 폴백 | `GlyphworkService.showNow`가 렌더 결과를 `DialogFactory.gui`에 넘깁니다. `DialogBody.plainMessage` 한 개가 생성되고 `DialogFactory.show`가 `Audience.showDialog`를 호출합니다. 팩 미설치 또는 일반 표시 모드에는 `showFallback`이 별도 바닐라 Dialog 본문을 생성합니다. |
| 리소스팩 | `GlyphworkPlugin.build`가 스킨, 폰트, 이미지 및 아이콘을 조립합니다. `PackService.publish`는 SHA-1을 기준으로 게시하고, `PackService.send`는 플레이어에게 Adventure 리소스팩 요청을 보냅니다. Glyphwork의 자체 HTTP 호스팅, 외부 호스팅, 제공 팩 병합 경로를 재사용할 수 있습니다. |
| 세션과 갱신 | `GlyphworkService`는 UUID별 세션에 스택, 상태와 generation을 둡니다. `show`는 화면 교체 시 generation을 올리고 `redraw`는 유지하면서 Dialog 전체를 다시 보냅니다. `scheduleRefresh`는 주기 및 `View.redrawAfter`로 계산한 타이머를 관리합니다. |
| 종료와 교체 | 종료 버튼과 ESC는 `exited` 콜백으로 처리되며 접속 종료는 `forget`으로 처리됩니다. `open`, `close` 및 화면 전환은 세션 스택을 갱신합니다. 외부 화면 전환은 refresh의 인벤토리 검사만으로 모두 관찰할 수 없습니다. |

소스는 [공개 API](https://github.com/flyingfinger1/Glyphwork/blob/v1.6.0/docs/api.md), [SceneRenderer](https://github.com/flyingfinger1/Glyphwork/blob/v1.6.0/src/main/java/de/flyingfinger/glyphwork/render/SceneRenderer.java), [LineBuilder](https://github.com/flyingfinger1/Glyphwork/blob/v1.6.0/src/main/java/de/flyingfinger/glyphwork/render/LineBuilder.java), [GlyphworkService](https://github.com/flyingfinger1/Glyphwork/blob/v1.6.0/src/main/java/de/flyingfinger/glyphwork/core/GlyphworkService.java), [DialogFactory](https://github.com/flyingfinger1/Glyphwork/blob/v1.6.0/src/main/java/de/flyingfinger/glyphwork/dialog/DialogFactory.java), [팩 코드](https://github.com/flyingfinger1/Glyphwork/tree/v1.6.0/src/main/java/de/flyingfinger/glyphwork/pack)를 기준으로 확인했습니다.

## Minecraft 26.3 Dialog

공식 클라이언트 JAR을 JDK 25의 `javap -p -c`로 검사했습니다.

- `ClientboundShowDialogPacket`은 `Holder<Dialog>`를 담습니다. `ClientCommonPacketListenerImpl.handleShowDialog`와 `handleClearDialog`가 클라이언트의 기존 화면 전환을 처리합니다. 패킷에 Glyphwork 세션을 나타내는 필드는 없습니다.
- `DialogBodyHandlers$PlainMessageHandler.createControls`는 본문마다 중앙 정렬된 `FocusableTextWidget`을 만듭니다. Glyphwork Scene 전체가 그 위젯 하나에 들어갑니다. `DialogScreen.init`은 위젯 본문을 `ScrollableLayout`으로 감쌉니다.
- `MultiLineTextWidget.visitLines`와 `ActiveTextCollector`가 바닐라 텍스트 경로의 관찰 지점입니다. `ClickableStyleFinder.accept`는 정렬된 X 좌표, 텍스트, pose, opacity, scissor를 `GuiTextRenderState`에 전달합니다. 포인터 아래에서 클릭 가능한 스타일이 발견되면 이전 선택을 덮어씁니다.
- `Font`는 스타일의 폰트와 코드 포인트로 글리프를 조회해 advance를 계산합니다. 글리프 수집 단계에서 시각 결과를 바꿀 여지는 있습니다. 동일한 변환이 클릭 테스트와 호버에도 적용되는지, 레이아웃 캐시와 바닐라 scissor에 어떻게 반영되는지는 패치와 실제 화면으로 검증해야 합니다.

관련 자료는 [Minecraft 26.3 릴리스](https://www.minecraft.net/en-us/article/minecraft-java-edition-26-3), [Paper Dialog API](https://docs.papermc.io/paper/dev/dialogs/), [Fabric 26.3 네트워킹 구현](https://github.com/FabricMC/fabric-api/tree/26.3/fabric-networking-api-v1)입니다.

### 요소 식별과 변환의 구현 경계

서버 렌더 훅은 `SceneRenderer`의 요소 진입과 `LineBuilder`의 글리프·텍스트·hitbox 출력에 동일한 요소 ID를 남겨야 합니다. 추가될 메타데이터는 줄 내 위치, 최종 출력 순서 및 역할을 기록합니다. 배경 프레임과 나중 줄의 텍스트가 하나의 요소에 속하는 경우에도 ID는 같습니다. 중첩 콘텐츠는 잘림 결과와 실제 그려진 영역을 기준으로 기록해야 합니다. 병합 후 텍스트 위치로 매칭할 경우 Bidi, 한글 및 줄바꿈을 검증해야 하므로, 초기 실험에서는 이벤트와 충돌하지 않는 스타일 마커를 후보로 검토합니다.

협상에 성공한 플레이어의 Dialog에는 제어 문자나 화면에 보이는 문자열에 의존하지 않는 렌더 토큰을 넣을 수 있는지 먼저 검증합니다. Dialog와 메타데이터는 동일한 토큰과 revision으로 결합하고 연결별 대기 저장소에 만료와 크기 제한을 둡니다. 화면 교체, 연결 종료, 서버 닫기 시 결합 상태를 정리합니다.

애니메이션의 첫 검증 대상은 바닐라 글리프 출력에 적용하는 전체 pose와 opacity, 그리고 버튼 글리프 묶음의 단일 변환입니다. 버튼의 원래 그리기 순서를 유지한 채 동일한 역변환을 hit test에 적용하고, clip을 벗어난 클릭은 무시합니다. 부분 갱신은 준비된 에셋과 같은 토큰의 본문 텍스트부터 검증합니다. 글리프 레이아웃을 안전하게 무효화할 수 없을 경우 `Glyphwork.redraw(Player)`가 전체 갱신 경로입니다. 탭·스크롤의 미전송 콘텐츠에는 별도의 사전 전송 또는 요청이 필요합니다.

## Canvas 지역 스레드 검토

업스트림 Glyphwork의 `plugin.yml`에는 Folia 지원 선언이 없습니다. 스케줄러뿐 아니라 렌더러와 세션의 소유권도 포크 작업 범위입니다. [Glyphwork plugin.yml](https://github.com/flyingfinger1/Glyphwork/blob/v1.6.0/src/main/resources/plugin.yml) · [Canvas Plugin Setup](https://docs.canvasmc.io/canvas/developers/plugins/project-setup/) · [Folia 26.3 로딩 및 스레딩 설명](https://github.com/PaperMC/Folia/blob/ver/26.3.x/README.md)

| 항목 | 소스에서 확인한 위험과 포팅 방향 |
| --- | --- |
| BukkitScheduler, Dialog, 주기 갱신 | `GlyphworkService`의 클릭, 종료, 입력 폼 및 redraw 타이머와 `MenuTriggers`의 플레이어 작업이 Bukkit 스케줄러를 사용합니다. 플레이어 조회·Dialog 열기와 닫기·콜백·팩 전송은 `EntityScheduler`에 둡니다. `RegionScheduler`는 플레이어 대신 고정된 위치가 소유자인 작업에 사용합니다. |
| 지역 이동과 종료 | 고정 지역에 등록한 refresh는 플레이어를 따라가지 않습니다. 엔티티 스케줄러에서 대상 세션과 generation을 대조하고, 퇴장 시 정리와 이전 태스크 무효화를 확인해야 합니다. Canvas의 서로 떨어진 두 지역과 순간이동으로 재현합니다. |
| 세션 저장소 | 업스트림의 UUID별 `HashMap`에 지역 스레드가 동시 접근할 수 있습니다. 공유 인덱스만 동시 접근을 허용하고 각 세션과 UI 상태는 해당 EntityScheduler에 귀속합니다. `redraw(String)`처럼 여러 플레이어를 다루는 호출은 기존 동기 반환값 의미까지 검토해야 합니다. |
| 렌더러 상태 | 공유 `SceneRenderer`의 `missingFaces`, `iconsThisPass`, `packIconsThisPass`는 렌더 호출마다 수정됩니다. 렌더별 상태를 호출 범위에 두고, 시트와 폰트는 불변 스냅샷으로 발행해야 합니다. |
| 플레이어 머리 | `SkinFaces`에는 프로필과 HTTP 비동기 체인이 있지만, 다른 온라인 플레이어의 `getPlayerProfile` 조회와 렌더 완료 후 BukkitScheduler 콜백이 있습니다. 조회 대상과 다시 그릴 플레이어의 소유 스레드를 구분하고 HTTP·디코딩·디스크 접근은 비동기에 둡니다. |
| 팩과 이미지 | `PackService`의 플레이어별 상태 컬렉션은 동시 접근형입니다. 추가로 공유 설정, 해시와 HTTP 게시 상태 발행, 온라인 전체에게 다시 보낼 때의 플레이어 접근을 검토해야 합니다. `GlyphworkPlugin.imageSizeAsked` 및 reload의 팩 생성·파일 I/O는 비동기로 실행하고, 공유 설정 게시를 글로벌 컨텍스트에 모읍니다. |
| 전역 상태와 메뉴 | `MenuCommands`의 명령 갱신, `MenuTriggers`의 인벤토리, `Menus`의 전역 등록 및 쿨다운, `Sources`의 온라인 플레이어·월드 조회를 별도로 확인해야 합니다. 변경은 GlobalRegionScheduler 또는 해당 소유자에게 보내며 렌더에서는 읽기용 스냅샷을 사용합니다. |

## 빌드 기준과 단계

| 의존성 | 선택 근거 |
| --- | --- |
| Java 25 / Minecraft 26.3 | 로컬 Temurin 25.0.3과 공식 26.3 클라이언트 JAR을 확인했습니다. |
| Gradle 9.6.1 / Fabric Loom 1.17.21 | Fabric 26.3 안내의 Gradle 9.6 및 Loom 1.17 계열을 선택했습니다. Wrapper에 Gradle 공식 체크섬을 고정했습니다. |
| Kotlin 2.5.0 / Fabric Language Kotlin 1.14.4+kotlin.2.5.0 | Gradle Plugin Portal과 Fabric Maven에서 해당 버전을 확인했습니다. |
| Fabric Loader 0.19.5 / Fabric API 0.168.0+26.3 | Fabric 26.3 안내의 Loader와 Fabric Maven에 게시된 26.3용 API를 사용합니다. |
| Canvas API 26.3.build.993-stable | Canvas의 26.3 안정 채널 #993과 공식 Maven 아티팩트가 일치합니다. |
| Glyphwork API 1.6.0 | 공식 릴리스의 API JAR를 `compileOnly`로 사용하며, 런타임 클래스는 `depend: [Glyphwork]`로 해석합니다. |

[Fabric 26.3 릴리스 안내](https://fabricmc.net/2026/09/15/263.html) · [Fabric 예제 빌드](https://github.com/FabricMC/fabric-example-mod/blob/26.3/build.gradle) · [Gradle 9.6.1](https://github.com/gradle/gradle/releases/tag/v9.6.1) · [Kotlin Gradle 플러그인](https://plugins.gradle.org/plugin/org.jetbrains.kotlin.jvm/2.5.0) · [Canvas 26.3 #993 커밋](https://github.com/CraftCanvasMC/Canvas/commit/346d02b) · [Canvas API POM](https://maven.canvasmc.io/releases/io/canvasmc/canvas/canvas-api/26.3.build.993-stable/canvas-api-26.3.build.993-stable.pom)

1. Phase 1은 공통 모듈과 두 플랫폼의 진입점, 실제 Glyphwork Scene 기반 테스트 명령의 빌드 및 산출물을 확인합니다.
2. Phase 2는 Canvas에서 업스트림 로드 동작을 확인하고, 호환성 변경을 버전이 고정된 Glyphwork 포크에서 검증합니다. 최소 승인 기준은 지역 간 동시 GUI, 팩 전송, 클릭과 닫기, refresh 및 순간이동입니다.
3. Phase 3은 통신 협상, 세션 토큰 결합, 요소 매핑을 검증합니다. 이후 Phase 4~7에서 렌더·클릭 변환, 확장 입력, 상태와 부분 갱신, 멀티스레드와 성능 검증을 진행합니다.

## 검증 결과 · 2026-12-04

### Phase 1 빌드와 Fabric 시작

- JDK 25.0.3에서 `gradlew.bat build`가 성공했습니다. 서버 JAR에는 공통 모듈 및 Kotlin 런타임, 클라이언트 JAR에는 Loom이 중첩한 공통 JAR를 확인했습니다. 서버 JAR의 클래스 목록에 Canvas, Bukkit, Minecraft, Glyphwork API나 클라이언트 클래스가 포함되지 않았습니다.
- `gradlew.bat clean build --offline`도 성공했습니다. Gradle은 Gradle 10에서 제거될 사용 방식에 대한 경고를 표시했습니다.
- `gradlew.bat :client:runClient`가 Minecraft 26.3과 Fabric Loader 0.19.5를 시작했습니다. 렌더 스레드에서 `GlyphworkExtension client loaded. Protocol version: 1.`이 찍혔고 클라이언트 창 생성과 리소스 초기화, 정상 종료까지 확인했습니다. 개발 세션의 온라인 계정 조회에는 인증 오류가 있었습니다.

### Phase 2 Canvas 로더 사전 검증

- 공식 Canvas 배포 JAR의 패치 적용과 부트스트랩을 확인했습니다. 전체 서버 실행은 로컬 환경에서 Minecraft 서버 EULA 확인 단계에서 종료됐습니다.
- 동일한 Canvas #993 배포본의 `FileProviderSource.registerProviders`에 공식 Glyphwork 1.6.0 플러그인 JAR를 입력하는 격리 실행을 별도로 수행했습니다. 실제 Canvas 로더가 Glyphwork를 Folia 미지원 플러그인으로 거부했습니다. `SpigotPluginProviderFactory.build`가 `PluginDescriptionFile.isFoliaSupported()`를 검사하는 것도 바이트코드에서 확인했습니다.
- `depend: [Glyphwork]` 때문에 공식 배포본만 사용한 확장 플러그인의 서버 활성화는 차단됩니다.

### 포크 및 확장 기능 후속 작업

- [Canvas 패치](../glyphwork-fork/canvas.patch)는 플레이어 작업을 EntityScheduler, 전역 명령·등록 작업을 GlobalRegionScheduler, 실행 중 팩 생성 및 이미지 다운로드를 비동기 실행으로 옮깁니다. 공유 세션 인덱스와 지역 소유 세션, 호출별 렌더 상태를 분리했습니다. 서버 전역 메뉴 목록은 월드와 플레이어 스냅샷에서 값을 읽습니다. 공개 API의 `redraw(String)`은 Canvas 지역에서는 즉시 처리한 수와 다른 엔티티 스케줄러가 수락한 수를 함께 반환합니다.
- 공식 아카이브에 [요소 표시 패치](../glyphwork-fork/elements.patch)까지 적용한 뒤 Canvas API로 포크를 빌드했습니다. 기존 테스트와 동시 머리 렌더 및 표시 마커 회귀 테스트를 포함한 195개 테스트를 통과했습니다. Canvas #993의 실제 `FileProviderSource.registerProviders`를 격리 호출해 포크와 확장 플러그인 두 공급자가 등록되는 것도 확인했습니다.
- Fabric 개발 클라이언트의 상세 Mixin 로그에서 `AbstractStringWidgetMixin`이 Minecraft의 `AbstractStringWidget`에 적용되는 것을 확인했습니다.
- Java 25의 `gradlew.bat clean build --offline`에서 세 모듈의 산출물과 공통 프로토콜 테스트 3개가 통과했습니다.
- 양방향 바이너리 협상은 서버와 클라이언트가 공유하는 버전과 기능 비트를 사용합니다. 장면 제목의 비표시 토큰과 payload 세션 UUID가 맞을 때만 클라이언트가 요소 정보를 사용합니다. 본문 안의 요소 스타일 마커는 Glyphwork 원본 프레임, 텍스트, hitbox에 같은 루트 슬롯을 남깁니다. Kotlin DSL은 슬롯에 안정적인 요소 ID를 연결합니다.
- 서버는 구독한 이벤트만 받고, 엔티티 스레드에서 연결, 세션, Scene 인스턴스, revision 및 등록 핸들러를 대조합니다. 클라이언트는 바닐라 텍스트의 클릭 우선순위를 사용하고, 우클릭과 가운데 클릭을 전송했을 때만 해당 입력을 소비합니다. 버튼 효과는 클라이언트 시간 기반 색상 효과이며 원래 글리프 좌표를 유지합니다.
- 색상 부분 갱신은 한 요소와 새 revision을 전송합니다. 클라이언트는 revision 간격을 발견하면 현재 스냅샷을 요청합니다. 원래 텍스트 위젯에 색상만 적용하므로 레이아웃을 다시 계산할 필요가 없습니다. 바닐라용 콜백이 등록된 경우에는 기존 Scene 값을 바꾼 뒤 Glyphwork redraw를 호출합니다.

### 통합 검증과 후속 구현

실제 플레이 검증에는 바닐라·Fabric 간 같은 씬, 팩 승인·거부, 클릭 우선순위, ESC·교체, 서로 떨어진 지역에서의 동시 접근과 순간이동이 포함됩니다. FPS·프레임 시간, 메모리 및 네트워크 부하 측정도 이 실행 환경이 필요합니다.

제공받은 호스트에서 Canvas #993과 두 플러그인 JAR의 체크섬을 확인하고, 사용자 확인 후 전용 테스트 서버를 기동했습니다. 서버 폴더를 `/root/minecraft-server`로 옮겨 다시 기동한 뒤 Canvas의 준비 완료 로그와 두 플러그인의 활성화를 확인했습니다. 임베디드 HTTP 서버에서 받은 팩의 SHA-1이 생성된 팩과 일치했습니다. 테스트 포트 `25586`과 팩 포트 `28765`는 호스트의 루프백에만 바인딩합니다. 클라이언트 UI 검증 중 컴퓨터 사용이 사용자에 의해 중단되어 플레이 검증이 남아 있습니다.

이후 Docker의 Minecraft 실행을 종료하고 Debian 호스트의 Temurin 25 JRE와 `minecraft-server.service`로 전환했습니다. `canvas.jar`, `server.properties`, `plugins/`, `world/`, `logs/`는 `/root/minecraft-server` 바로 아래에 있으며 준비용 디렉터리는 삭제했습니다. Minecraft 외부 포트 `39748`에서 26.3 서버 상태 응답을 확인했습니다. 사용자가 `39749` 공개 경로를 연 뒤 리소스팩 외부 다운로드가 HTTP 200으로 성공했고, 385,073바이트 전체의 SHA-1이 서버 측 해시와 일치했습니다.

Fabric 26.3 개발 클라이언트로 공개 주소에 직접 접속했습니다. 공개 서버 자체는 상태 조회에 응답했고, 플레이어 로그인은 개발 계정의 유효한 로그인 세션이 없어 `Invalid session`에서 중단됐습니다. 다음으로 같은 두 플러그인과 공개 팩 URL을 사용하는 루프백 Canvas에서 동일 클라이언트를 실행했습니다. 공개 팩과 Windows에서 생성한 팩을 풀어 비교한 결과 302개 항목의 내용이 모두 일치했습니다. 공개 팩의 정확한 해시를 지정한 클라이언트 연결에서 `SUCCESSFULLY_LOADED`, 글리프 메뉴 렌더링, Glyphwork 버튼 클릭의 채팅 응답을 확인했습니다.

현재 구현된 애니메이션은 버튼 호버 및 누름 색상입니다. 전체 Dialog의 Fade·Scale·Slide, 좌표가 변하는 요소와 동일하게 움직이는 hitbox, 더블 클릭·휠·드래그·키 이벤트, 슬라이더·탭·스크롤의 로컬 상호작용, 색상 외의 글리프·텍스트·레이아웃 부분 갱신은 후속 구현 범위입니다. 바닐라 텍스트의 렌더와 hit test 모두에서 동일한 좌표 변환을 검증해야 크기나 위치를 바꾸는 애니메이션을 활성화할 수 있습니다.
