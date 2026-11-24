# RainRoute Backend

서울 지역의 도보·대중교통 경로를 조회하고 기상청 레이더로 경로별 비 노출을 비교하는 Kotlin Spring Boot 서버입니다.

## 서버 실행

JDK 21이 필요합니다. 저장소 루트에서 `backend/`로 이동한 뒤 `KAKAO_REST_API_KEY`와 `KMA_API_KEY`를 환경 변수로 설정하고 실행합니다.

```powershell
cd backend
.\gradlew.bat bootRun
```

기본 포트는 8082이고, `GET /health`로 실행 상태를 확인할 수 있습니다. macOS와 Linux에서는 `./gradlew bootRun`을 실행합니다.

## 앱 연동 API

- `GET /api/mad/places?q=검색어`로 장소를 검색합니다.
- `POST /api/mad/routes`로 경로와 구간별 비 노출 정보를 조회합니다. 강수를 추정한 경로에는 `rain_source`가 포함됩니다.
- `GET /api/mad/radar`로 서울 주변의 최근 관측을 조회합니다. 응답의 `cells`는 북쪽부터 행 순서로 나열한 500m 격자이며, 숫자 0~4는 각각 무강수·약함·보통·강함·자료 없음을 나타냅니다.

## 레이더 캐시와 시연 재생

서버는 기상청 HSR 수치자료를 받으면서 서울 주변과 이동 추정에 필요한 영역만 남깁니다. 압축한 최근 두 장은 `RAINROUTE_RADAR_CACHE_DIR`(기본 `.rainroute-radar`)에 저장합니다. 다음 5분 관측을 요청할 때 직전 프레임을 재사용하며 서버를 재시작해도 파일을 읽어 쓸 수 있습니다.

11월 18일 관측으로 시연하려면 서버 시작 전에 아래 값을 설정합니다.

```sh
RAINROUTE_RADAR_REPLAY_AT=2026-11-18T11:40 ./gradlew bootRun
```

시각은 한국시간 기준 5분 단위입니다. `GET /api/mad/radar?replay=true`는 지정된 관측 한 장을 표시합니다. 경로 요청에 `"radar_replay": true`를 보내면 직전 5분 관측도 사용해 관측 10분 뒤를 기준으로 강수 노출을 계산합니다. 재생 관측은 별도의 캐시에 저장하고 결과에 `radar_replay_at`으로 원래 관측시각을 표시합니다. 일반 경로 요청은 현재 관측을 사용합니다.

이미 확보한 응답을 사용하려면 `RAINROUTE_RADAR_REPLAY_SOURCE_DIR`에 파일이 있는 디렉터리를 지정합니다. 위 시각의 미리보기에는 `hsr-202611181140.bin`, 경로 계산에는 `hsr-202611181135.bin`도 필요합니다. 파일은 API허브 HSR 수치조회 `qcd=MSK&disp=B` 응답 형식이며, 최초 재생 뒤 압축 캐시에서도 읽을 수 있습니다.

## 테스트와 데이터 출처

`backend/`에서 `./gradlew test`(Windows에서는 `.\gradlew.bat test`)를 실행하면 외부 API 키 없이 레이더 재생과 캐시를 테스트할 수 있습니다.

지붕 보행로 자료는 `backend/`에서 `python3 tools/fetch_covered_paths.py`로 갱신할 수 있습니다.

- [Android 프로젝트](../android/)가 이 API를 사용합니다. 강수 분석은 [froglike6/rainroute](https://github.com/froglike6/rainroute)의 구현에서 출발했습니다.
- 장소·경로는 카카오, 강수 관측은 기상청 APIHub를 사용합니다.
- 지붕이 있는 보행로 데이터는 [© OpenStreetMap 기여자](https://www.openstreetmap.org/copyright)의 ODbL 데이터를 포함합니다.
