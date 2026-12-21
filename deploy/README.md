# 职镜 · Linux 服务器部署

本目录与服务器压缩包使用同一套 Docker Compose 配置。主机需有 Docker Engine、Docker Compose v2、OpenSSL、gzip 和可用磁盘空间。首次拉取镜像需要联网。安装前请确认当前目录由维护人员独占，端口未被其他服务占用。

## 1. 先在服务器本机验证

收到服务器包后执行以下命令。

```sh
tar -xzf offer-check-1.0.0-server.tar.gz
cd offer-check-server
sha256sum -c SHA256SUMS
sh init.sh
docker compose config --quiet
docker compose up -d --wait --wait-timeout 180
docker compose ps
curl -fsS http://127.0.0.1:18201/api/health
curl -fsS http://127.0.0.1:18201/api/auth/config
```

若从 Git 源码构建，在仓库根目录先执行 `sh scripts/build.sh`，再进入 `deploy` 并从 `sh init.sh` 开始。脚本首次会从 `../backend/target` 复制 JAR。更新时需自行替换部署目录下的 JAR。

- 成功时健康检查返回 `"status":"UP"`，身份配置包含 `"demo":false` 和 `"reviewerAvailable":true`。前端与 API 同源，首次进入没有演示账号和样例。
- `init.sh` 创建权限受限的 `.env`，重复执行会保留已有配置。使用受信任的本地编辑器查看其中的 `REVIEWER_LOGIN` 和 `REVIEWER_PASSWORD`，首次创建老师账号默认名为 `mentor`。请妥善保管凭据，不要发到聊天、提交到 Git 或截图。老师账号已存在时，修改环境变量不会重置密码。首次启动后也不要单独修改数据库密码变量，已有数据卷里的密码不会同步改变。
- 学生自行注册，老师使用预置账号登录。演示结束后如需停止新注册，将 `APP_REGISTRATION` 改为 `false`，用当前部署方式重新执行 `up -d --wait`。
- MySQL 8.4 在专用网络中使用命名卷 `mysql-data`。主机只绑定应用的 `127.0.0.1:18201`，默认不提供公网访问。可在首次启动前修改 `WEB_PORT`。请勿开放 3306 或公开应用的内部端口。
- 若等待超时，先看 `docker compose ps` 和 `docker compose logs --tail=60 app db`。排查镜像下载、磁盘容量、文件权限与数据库健康状态。日志中可能含运行环境信息，不要整份公开。

## 2. 有域名和公网服务器后开通 HTTPS

1. 将独立域名解析到服务器的公网地址。检查 A 记录和实际配置的 AAAA 记录，保证都能到达同一服务。在防火墙和安全组放行网站的 TCP 80 与 443。
2. 在 `.env` 中填入 `DOMAIN`，只写主机名，不带协议、端口和路径。不要使用学校未授权的主机名。已有反向代理时，可让原代理转发给上述回环地址，保留请求头，避免重复占用 80 和 443。
3. 用两份配置启动 Caddy 网关。首次向证书机构申请证书需要外网和正确的域名解析，网关启动成功后还应验证浏览器证书与 API。

```sh
docker compose -f compose.yaml -f public.yaml config --quiet
docker compose -f compose.yaml -f public.yaml up -d --wait --wait-timeout 180
docker compose -f compose.yaml -f public.yaml ps
docker compose -f compose.yaml -f public.yaml logs --tail=50 gateway
```

之后对整个站点执行 `up`、`stop` 等操作时继续带上这两份配置。Caddy 对 HTTP 请求自动重定向，并将请求体限制到 512 KB。应用对登录、注册请求做基础频率限制。长期公开服务前还应在入口设置限流、告警、日志保留和隐私告知，并限制运维账号权限。当前配置适用于课程演示，未进行生产容量或合规评估。

## 3. 完成课程的跨网络验收

电脑接校园网或家庭 Wi-Fi，手机关闭 Wi-Fi 使用蜂窝网络。用实际的 HTTPS 域名打开网站。手机注册一次性学生账号，电脑登录老师账号。只用虚构材料创建报告，发起复核，核对两端的同一申请编号，老师回复后让学生查看。最后删掉测试报告，再确认老师端同步消失。记录测试时间、网络类型、站点地址、编号和结果。截图需隐藏密码、私人信息和浏览器中的敏感内容。

本机容器与本地证书只能验证软件配置，无法验证 DNS、真实证书签发、外网路由和运营商网络。没有真实服务器时，这一项保持待验收。

## 4. 备份、恢复演练与升级

```sh
sh backup.sh
ls -l backups
```

脚本通过容器内的 `mysqldump` 做 InnoDB 一致性备份，保存为时间命名的压缩 SQL。备份包含用户材料、密码摘要和会话摘要，并未加密。应加密后转存到权限受限的异地位置，按约定清理过期备份。保管好原始 `.env`，避免与备份放在一起。

以下命令只在自己的测试实例中执行，先将 `FILE` 改为目标备份名。它新建一个独立库验证恢复，不覆盖应用正在使用的库。若同名演练库已存在，第一条建库命令将失败，应停止并更换库名。

```sh
set -eu
FILE=backups/offer-check-YYYYMMDD-HHMMSS.sql.gz
gzip -t "$FILE"
docker compose exec -T db sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -e "CREATE DATABASE oc_restore_check CHARACTER SET utf8mb4"'
gzip -dc "$FILE" | docker compose exec -T db sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot oc_restore_check'
docker compose exec -T db sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot oc_restore_check -e "SHOW TABLES; SELECT COUNT(*) FROM reviews;"'
```

正式恢复先暂停写入并另做当前备份。由维护人员在隔离环境核验后切换，清理恢复的旧会话，再检查登录、报告和复核。完成演练后按隐私要求处置演练库。升级应用前备份数据库、旧 JAR 和配置，在应用停止后更换 JAR，确保容器用户有读取权限，再使用对应配置重启。普通停机用 `docker compose stop`，保留数据卷。不要使用删除卷的参数。
