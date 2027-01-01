# SFTP 운영 가이드

[English](./SFTP-GUIDE.md) | **한국어**

`S2SftpFileManagerImpl`(JSch), `SpringSftpConfig`(Spring Integration), `S2UploadQueue`의 기본값과 조절 방법을 정리합니다.

## 1. 기본값의 기준: 일반 운영 서버

| 항목 | 기준 |
|---|---|
| SFTP 서버 | 4 vCPU / 8GB RAM / 1Gbps |
| 앱 서버 | 2대 |
| sshd_config | OpenSSH 기본값 그대로 (`MaxStartups 10:30:100`) |

이 환경에서 **서버 설정을 바꾸지 않아도** 연결이 끊기거나 서버가 무리하지 않도록 기본값을 잡았습니다. 기본값일 뿐이며 모두
아래 이름으로 바꿀 수 있습니다(6절 예시).

| 설정 | JSch (`S2SftpFileManagerImpl`) | Spring (`application.yml`) | 기본값 | 이유 |
|---|---|---|---|---|
| 최대 연결(세션) 수 | 생성자 `sessionMaxTotal` | `sftp.pool.max-total` | 64 | 상한일 뿐 연결은 필요할 때만 열고 30분 안 쓰면 닫음. 작은 파일 초당 약 200건 |
| 미리 열어 둘 연결 수 | 생성자 `sessionMinIdle` | `sftp.pool.min-idle` | 8 | 기동 직후 첫 요청이 연결 맺기를 기다리지 않음 |
| 한가할 때 남길 연결 수 | (= 최대) | `sftp.pool.max-idle` | 32 | |
| 동시 신규 연결 | 생성자 `maxConcurrentConnects` 또는 JVM 옵션 `-Ds2.sftp.maxConcurrentConnects` | `sftp.pool.max-concurrent-connects` | 4 | 앱 2대 × 4 = 8 < `MaxStartups` 첫 값 10 → 서버가 연결을 무작위로 끊지 않음 |
| 연결을 기다리는 시간 | 생성자 `sessionMaxWaitMillis` | `sftp.pool.max-wait-millis` | 30초 / 10초 | 넘으면 재시도(최대 3번) 후 실패 |
| 연결·인증 제한 시간 | (`sessionMaxWaitMillis` 와 같음) | `sftp.timeout-millis` | 30초 | |
| 서버 응답 대기 한도 | (시스템 프로퍼티 `s2.sftp.responseTimeoutMs`) | `sftp.response-timeout-millis` | 30초 | 지나면 그 연결을 버리고 요청을 실패시킨다. 데이터를 보내는 동안은 60초 |
| 큐 동시 전송 수 | `S2UploadQueue.Builder.concurrency` | | 8 | 큐가 풀의 일부만 써서 화면 요청도 연결을 얻음 |
| 큐 대기 상한 | `maxQueued` | | 1000 | 넘으면 바로 거절 (`RejectedExecutionException`) |
| 임시 디스크 여유 | `minFreeDiskBytes` | | 1GB | 임시 파일이 앱 서버 디스크를 채우지 않음 |

연결 수의 실제 한계는 메모리보다 **디스크 I/O·대역폭**(동시 전송을 늘려도 한 건씩 느려짐)과 **계정 프로세스·파일 수 한도
(`ulimit -u`/`-n`)**입니다. sshd 는 연결마다 프로세스를 띄우므로, 앱 2대 × 64 = 연결 128개가 그 한도 안에 드는지 확인합니다.

## 2. 어떻게 동작하나

- **풀:** 연결(SSH 세션)마다 SFTP 채널을 한 번에 하나만 엽니다. 그래서 서버의 `MaxSessions`는 늘릴 필요가 없습니다. 연결은 최대치까지만 열고, 모두 사용 중이면 호출 측이 기다립니다.
- **동시 신규 연결 제한:** 요청이 몰리거나 배포 직후여도 새 연결은 정해진 수씩 차례로 맺습니다.
- **업로드 큐:** 요청 스레드는 임시 파일에 받기만 하고 바로 돌아옵니다. 실제 전송은 정해진 수만큼만 백그라운드에서 하고, 일시적 실패는 멈춘 곳부터 이어서 다시 시도합니다(8.4절).
- **연결 유지 확인:** 60초마다 확인하고 3번 연속 응답이 없으면 끊습니다. 방화벽·NAT 가 유휴 연결을 끊는 것도 막습니다.
  Spring Integration 6.4(Spring Boot 3.4) 미만의 `SpringSftpConfig` 는 이 기능을 켤 수 없어, 대신 풀이 60초마다 유휴 연결에 요청을 보내 확인합니다.
- **옛 버전의 `known_hosts`:** Spring Boot 3.0(Apache MINA SSHD 2.9)은 접속 주소가 IP 면 이름으로 바꿔 비교합니다. IP 만 적힌 항목은 맞지 않아
  `Server key did not validate` 로 거부될 수 있으니 이름도 함께 적습니다(`192.0.2.10,sftp.example.com ssh-ed25519 …`).
- **인증:** 연결을 새로 맺을 때마다 개인키 파일 → 비밀번호 → ssh-agent(`SSH_AUTH_SOCK`) 순으로 고릅니다. 개인키 경로가 없거나, 있어도 그 파일을 키로 읽지 못하면(없음·권한·형식·암호 틀림 — WARN 로그는 처음과 까닭이 바뀔 때만) 다음 수단으로 넘어갑니다.
  셋 다 없으면 연결을 시도하지 않고 그 작업이 바로 실패합니다(재시도 없음, 까닭을 담은 한 줄 WARN 로그). 앱 기동은 막지 않으며, 나중에 `ssh-add` 로 키를 넣으면 다음 작업부터 연결됩니다.
  ssh-agent 는 키를 파일로 두지 않는 개발 PC 용입니다 — 운영 서버는 개인키 파일(비밀값 저장소에서 마운트)을 씁니다.

## 3. 증상별 조절

| 증상 (로그·예외) | 원인 | 조절 |
|---|---|---|
| `Retries exhausted`(JSch), `Cannot get an SFTP session`(Spring)이 가끔, 짧게 몰릴 때만 | 순간적으로 연결이 모두 사용 중 | 연결을 기다리는 시간을 조금 늘림 |
| 위 실패가 자주 나고, 서버 CPU·메모리·대역폭에 여유가 있음 | 동시 사용량이 최대 연결 수보다 많음 | 최대 연결 수를 64 → 128 로 올림 (서버 한도 확인, 4절) |
| 큰 파일·일괄 업로드 때만 위 실패가 남 | 대역폭이 한계라 전송이 오래 연결을 붙잡음 | 풀은 그대로 두고 `S2UploadQueue`로 보냄. 큐 동시 수는 오히려 낮춤 |
| `Upload queue is full` | 큐에 쌓인 업로드가 상한을 넘음 | 사용자에게 다시 시도 안내. 계속되면 서버에 여유가 있을 때만 큐 동시 수를 올리고, `maxQueued`를 올림 |
| `Not enough disk space for upload temp files` | 앱 서버 임시 디스크 부족 | 임시 폴더(`tempDir`)를 넉넉한 디스크로 옮기거나 `maxQueued`를 낮춤 |
| 배포 직후 첫 요청들만 느림 | 연결을 맺는 중 | 미리 열어 둘 연결 수를 평소 동시 사용량만큼 올림 |
| `Too many SFTP connections are opening at once` | 새 연결을 기다리는 요청이 많음 (콜드스타트·연결이 자주 끊김) | 미리 열어 둘 연결 수를 올림. 서버 `MaxStartups`에 여유가 있으면 동시 신규 연결을 올림 |
| 연결 중 `Connection closed`, `connection is closed by foreign host`가 몰릴 때 남 | 서버 `MaxStartups`가 인증 전 연결을 끊음 | 동시 신규 연결을 낮추거나, 서버 `MaxStartups` 첫 값을 (앱 서버 수 × 동시 신규 연결)보다 크게 |
| 연결 시간 초과가 잦음 (서버가 멀거나 느림) | 핸드셰이크가 제한 시간 안에 안 끝남 | 연결·인증 제한 시간과 연결을 기다리는 시간을 늘림 |
| SFTP 서버 메모리·프로세스 부족 | (앱 서버 수 × 최대 연결 수)가 서버 한도를 넘음 | 앱 서버당 최대 연결 수를 낮추고 대량 작업은 큐로 |

## 4. 규모별 출발점

수치는 부하 시험으로 확인해야 할 **출발점**입니다.

| 규모 | SFTP 서버 | 앱 서버 | 최대 연결 | 미리 열기 | 동시 신규 연결 | 큐 동시 수 | sshd_config |
|---|---|---|---|---|---|---|---|
| 작은 서버 | 2C / 4GB, 다른 서비스와 공유 | 1~2대 | 32 | 4 | 4 | 4 | 바꾸지 않음 |
| 일반 (기본값) | 4C / 8GB | 2대 | 64 | 8 | 4 | 8 | 바꾸지 않음 (`internal-sftp` 권장) |
| 중간 | 4~8C / 8~16GB | 3~4대 | 64 | 8 | 4 | 8 | `MaxStartups 30:30:200`, `Subsystem sftp internal-sftp` |
| 큰 규모 | 8C / 16GB 이상 | 4대 이하 | 128 | 16 | 8 | 16 | `MaxStartups 60:30:400`, `internal-sftp`, 계정 `ulimit -u`/`-n` 확인 |

- `MaxStartups` 첫 값은 항상 **(앱 서버 수 × 동시 신규 연결)보다 크게** 둡니다.
- `Subsystem sftp internal-sftp`로 두면 연결마다 `sftp-server` 프로세스를 하나 더 띄우지 않습니다.
- SFTP 서버의 업로드 폴더는 별도 파티션이나 쿼터를 두고 사용량 경보를 다는 것을 권합니다. 디스크가 가득 차는 것이 서버를 멈추게 하는 가장 흔한 원인입니다.

## 5. 처리량 어림잡기

**동시 전송 수 ≈ 초당 전송 건수 × 전송 1건에 걸리는 시간(초)**

| 파일 | 1건 시간 | 연결 64개로 | 한계 |
|---|---|---|---|
| 1MB 이하 (문서·이미지) | 0.1~0.3초 | 초당 약 200~600건 | 연결 수 |
| 10MB | 대역폭에 따라 | 100Mbps 에서 초당 약 1건, 1Gbps 에서 약 11건 | 대역폭 |
| 100MB | 대역폭에 따라 | 1Gbps 에서 초당 약 1건 | 대역폭 |

큰 파일은 연결 수가 아니라 대역폭이 한계라서, 최대 연결 수를 올려도 처리량은 늘지 않고 한 건씩 느려집니다. 이때는 큐 동시 수를 대역폭에 맞춰 둡니다(100Mbps 면 2~4).

## 6. 설정 예

**JSch**
```java
// 최대 연결 128, 미리 열기 16, 연결 대기 30초 (큰 규모). null 이면 기본값(64, 8, 30초)
FileManager sftp = new S2SftpFileManagerImpl(host, 22, "app", "/keys/id_ed25519", null, null,
        128, 16, 30_000, "/etc/ssh/known_hosts_sftp", false, 8);   // 마지막: 동시 신규 연결 (null: 4)
// 같은 JVM 의 모든 JSch 관리자에 한 번에 주려면 JVM 옵션 -Ds2.sftp.maxConcurrentConnects=8 (생성자 인자가 우선)
```

**Spring (`application.yml`)**
```yaml
sftp:
  host: sftp.example.com
  port: 22
  user: app
  private-key-path: /keys/id_ed25519
  known-hosts-path: /etc/ssh/known_hosts_sftp
  timeout-millis: 30000          # 연결·인증 제한 시간
  response-timeout-millis: 30000 # 서버 응답 대기 한도
  pool:
    max-total: 64                # 최대 연결 수 (기본값 64, 생략 가능)
    max-idle: 32
    min-idle: 8                  # 기동 직후 미리 열 연결 수
    max-wait-millis: 10000       # 연결을 기다리는 시간
    max-concurrent-connects: 4   # 동시 신규 연결
```

**업로드 큐**
```java
S2UploadQueue queue = S2UploadQueue.builder(sftp)
        .concurrency(8)              // 큐 동시 전송 수 (최대 연결 수보다 충분히 작게)
        .maxQueued(1000)
        .maxFileBytes(500L << 20)
        .tempDir(Path.of("/data/upload-tmp"))
        .build();
```

## 7. 지켜볼 것

- JSch 경고 로그 `세션 획득 실패 (시도 n/3) ... [Active: a, Idle: i, Max: m]`(한국어 로케일이 아니면
  `Cannot get a session (attempt n/3)`): `Active`가 `Max`에 자주 닿으면 3절 표를 따릅니다.
- `S2UploadQueue.getQueuedCount()`: 늘기만 하면 전송이 처리량을 못 따라가는 것입니다.
- SFTP 서버: `sshd` 프로세스 수, 메모리, 업로드 디스크 사용량, `MaxStartups`로 끊긴 연결(`/var/log/auth.log`의 `drop connection`).

## 8. 대용량 업로드 (수백 MB)

200~300MB 파일도 SFTP 쪽은 감당합니다. 한계는 대역폭이며(1Gbps 에서 250MB 는 약 2.3초, 회선을 꽉 채워 분당 약 26개), 그보다
**앞단의 크기·시간 제한과 디스크**가 먼저 막힙니다.

### 8.1 앞단 설정 (안 하면 SFTP 에 닿기 전에 거절됨)

**Spring Boot (`application.yml`)**
```yaml
spring:
  servlet:
    multipart:
      max-file-size: 300MB        # 기본 1MB
      max-request-size: 310MB     # 기본 10MB
      file-size-threshold: 0      # 받는 즉시 디스크로 (메모리에 두지 않음)
      location: /data/upload-tmp  # 큐 임시 폴더와 같은 디스크 (transferTo 가 복사 대신 이동)
server:
  tomcat:
    max-swallow-size: -1          # 크기 초과로 거절할 때도 연결을 끊지 않고 본문을 읽어 버림
```

**nginx**
```nginx
client_max_body_size   300m;   # 기본 1m
client_body_timeout    300s;   # 본문 읽기 사이의 최대 공백
proxy_request_buffering off;   # 본문을 디스크에 한 번 더 받지 않고 바로 넘김
proxy_send_timeout     300s;
proxy_read_timeout     300s;
```
로드밸런서의 유휴 시간 제한(예: AWS ALB 기본 60초)도 업로드 시간보다 길게 둡니다. 사용자 회선이 20Mbps 면 300MB 를 보내는 데만
2분쯤 걸립니다.

### 8.2 컨트롤러: 받은 파일을 옮겨서 큐에 넘기기

스트림으로 넘기면 multipart 임시 파일과 큐 임시 파일이 두 벌 생깁니다. `transferTo`로 받은 파일을 그대로 큐에 넘기면 한 벌이면
됩니다(같은 디스크면 복사가 아니라 이동).

```java
@PostMapping("/files")
public ResponseEntity<Void> upload(@RequestParam MultipartFile file) throws IOException {
    Path received = Files.createTempFile(Path.of("/data/upload-tmp"), "in-", ".part");
    file.transferTo(received.toFile());   // File 버전: 같은 디스크면 옮김 (Path 버전은 복사)
    try {
        uploadQueue.submit(received, "/upload/2026", storedName, false, true)   // true: 끝나면 received 삭제
                .whenComplete((size, error) -> fileService.markUploaded(id, error == null));
    } catch (RejectedExecutionException e) {
        Files.deleteIfExists(received);
        return ResponseEntity.status(503).header("Retry-After", "60").build();      // 큐가 가득 참
    }
    return ResponseEntity.accepted().build();                                       // 접수됨 (전송은 백그라운드)
}
```

### 8.3 큐 설정 정하기

| 설정 | 정하는 법 | 예 (임시 디스크 100GB, 1Gbps, 파일 최대 300MB) |
|---|---|---|
| `concurrency` | 대역폭 ÷ 건당 원하는 속도. 늘려도 전체 처리량은 그대로 | 4 (건당 약 27MB/s) |
| `maxQueued` | (임시 디스크 − 여유) ÷ 최대 파일 크기 | (100GB − 10GB) ÷ 300MB ≈ 300 |
| `minFreeDiskBytes` | 최대 파일 크기 × 동시 접수량 정도 | 10GB |
| `maxFileBytes` | 서비스 상한 (스트림으로 넘길 때만 적용) | 300MB |

```java
S2UploadQueue uploadQueue = S2UploadQueue.builder(sftp)
        .concurrency(4)
        .maxQueued(300)
        .minFreeDiskBytes(10L << 30)
        .maxFileBytes(300L << 20)
        .tempDir(Path.of("/data/upload-tmp"))
        .build();
```

### 8.4 이어 올리기

큐가 다시 시도할 때 SFTP 관리자는 **멈춘 곳부터 이어 보냅니다**. 300MB 중 250MB 에서 끊겼으면 나머지 50MB 만 보냅니다.

- 전송 중인 파일은 대상 옆의 숨김 파일 `.<이름>.<키>.s2part`에 쓰고, 다 받으면 대상 이름으로 바꿉니다. 그래서 다른 쪽이 덜 받은
  파일을 읽는 일이 없습니다.
- 부분 파일이 원본보다 크면(다른 내용) 처음부터 다시 쓰고, 다 보낸 뒤 크기가 원본과 다르면 지우고 실패로 처리합니다.
- 큐가 업로드를 포기하면 부분 파일을 지웁니다. 다만 앱이 강제 종료되면 남을 수 있으므로 SFTP 서버에서 하루 지난 것을 지웁니다.
  ```bash
  find /upload -name '.*.s2part' -mmin +1440 -delete   # cron, 매일
  ```
- 큐 없이 직접 쓸 때: `fileManager.writeFile(path, savePath, saveName, overwrite, resumeKey)` — 실패하면 같은 `resumeKey`로 다시
  부릅니다. 포기할 때는 `discardPartial(savePath, saveName, resumeKey)`.
- 덮어쓰지 않을 때는 이름을 바꾸기 직전에 대상이 있는지 확인합니다. SFTP 서버는 보통 이름을 바꿀 때 기존 파일을 덮으므로, 바로 그
  순간 다른 쪽이 같은 이름을 만들면 덮일 수 있습니다(저장 이름을 UUID 등으로 겹치지 않게 두면 문제없음).

### 8.5 SFTP 서버 디스크

300MB 짜리가 하루 수백 개면 하루 수십~수백 GB 가 쌓입니다. 업로드 폴더는 별도 파티션이나 쿼터에 두고 사용량 경보(예: 80%)를
답니다. 디스크가 가득 차면 업로드만이 아니라 같은 디스크를 쓰는 서비스가 함께 멈춥니다.

## 9. 운영 반영 체크리스트

코드가 할 수 없는, 운영 환경에서 사람이 할 일입니다. 처음 배포할 때와 규모를 바꿀 때 확인합니다.

- [ ] **서버 설정**(4절): 규모에 맞는 `MaxStartups`, `Subsystem sftp internal-sftp`. 계정의 `ulimit -u`/`-n`이
  (앱 서버 수 × 최대 연결 수)를 감당하는지 확인
- [ ] **파일 전용 계정**: 앱이 쓰는 계정은 SFTP 만 되고 셸은 막는다. 파일 폴더 밖으로 못 나가게 가둔다 — 키가 새어도 서버 명령을 못 돌린다.
  ```text
  # /etc/ssh/sshd_config
  Match User appfiles
      ForceCommand internal-sftp
      ChrootDirectory /srv/sftp          # 이 폴더는 root 소유·다른 사람 쓰기 불가, 앱이 쓰는 하위 폴더(예: upload)만 계정 소유
      AllowTcpForwarding no
      X11Forwarding no
  ```
  가둔 뒤에는 앱이 보는 경로가 그 폴더 기준이 된다(`/srv/sftp/upload` → `/upload`).
- [ ] **키는 파일로**: 앱 서버의 개인키는 권한 600, 앱 실행 계정만 읽게 둔다. 비밀값 저장소·배포 설정으로 넣고 저장소에 커밋하지 않는다.
  ssh-agent 인증(2절)은 키를 파일로 두지 않는 개발 PC 용이다 — 운영은 키 파일
- [ ] **접속 출처 제한**: `authorized_keys` 의 그 키 줄에 `restrict,from="<앱 서버 주소>"` 를 붙이고, 방화벽으로 SSH 포트를 앱 서버에서만 연다
- [ ] **호스트 키 고정**: 서버 호스트 키를 앱 서버의 `known_hosts`(6절 `known-hosts-path`)에 미리 넣는다. `allowUnknownHosts` 는 켜지 않는다(기본값이 확인함)
- [ ] **업로드 디스크**(8.5절): 별도 파티션이나 쿼터, 사용량 경보(예: 80%)
- [ ] **부분 파일 정리**(8.4절): SFTP 서버에 하루 지난 `.s2part`를 지우는 cron
  ```bash
  0 4 * * * find /upload -name '.*.s2part' -mmin +1440 -delete
  ```
- [ ] **앱 서버 임시 폴더**: `S2UploadQueue`의 `tempDir`과 multipart `location`을 같은 넉넉한 디스크에(8.2절)
- [ ] **스테이징 부하 시험**: 실제 파일 크기·동시 사용자 수로 업로드·다운로드를 몰아 보며 아래를 확인
  - SFTP 서버의 `sshd` 프로세스 수가 (앱 서버 수 × 최대 연결 수)를 넘지 않는지
  - `/var/log/auth.log`(또는 `secure`)에 `drop connection ... past MaxStartups`가 없는지 — 있으면 `MaxStartups`를 올리거나
    동시 신규 연결을 낮춤(3절)
  - 앱 로그에 세션 획득 실패(`세션 획득 실패` / `Cannot get a session`)가 몰리지 않는지, `S2UploadQueue.getQueuedCount()`가
    줄어드는지
  - 처리량이 5절 어림값과 크게 다르면 대역폭·디스크를 먼저 의심
- [ ] **배포 직후**: 로그에 `SFTP 세션을 미리 열었습니다`(`Opened SFTP sessions in advance`)가 남는지(미리 열기 동작 확인)
