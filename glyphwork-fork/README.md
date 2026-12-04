# Glyphwork Canvas 포크

공식 [Glyphwork v1.6.0 소스](https://github.com/flyingfinger1/Glyphwork/tree/v1.6.0)에 [Canvas 호환성 패치](canvas.patch)와 [요소 표시 패치](elements.patch)를 적용합니다. 소스 아카이브의 SHA-256을 고정하므로 업스트림 원본과 수정분을 독립적으로 확인할 수 있습니다. 업스트림 MIT 라이선스는 생성된 소스 트리에 그대로 있습니다.

Windows에서 저장소 루트에 JDK 25와 Git을 준비한 뒤 실행합니다.

```powershell
$source = ./glyphwork-fork/prepare.ps1
.\gradlew.bat -p $source '-PreleaseVersion=1.6.0-canvas.1' build
```

`-Archive`로 이미 다운로드한 공식 v1.6.0 소스 ZIP을 사용할 수 있습니다. 서버에 올릴 파일은 생성된 소스의 `build/libs/Glyphwork-1.6.0-canvas.1.jar`입니다. 확장 플러그인은 공식 API JAR로 계속 빌드하며, 실행 시 포크가 같은 Glyphwork 서비스를 제공합니다.

플러그인 로더 검사와 전체 서버·클라이언트 통합 검증 상태는 [아키텍처 분석](../docs/architecture-analysis.md)을 참고하세요.
