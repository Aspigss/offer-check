# 职镜 OfferCheck

**求职承诺核对与协同复核系统** · Spring Boot 3.5 · Vue 3 · TypeScript · MySQL 8

招聘广告写着「综合月薪 8–12K」，HR 说「固定底薪 8000 元」，录用通知却写「底薪 5000 元，绩效最高 3000 元」。签字之前，哪些金额可以直接比较？哪些条件还需要书面确认？

职镜把三份材料放在一起，保留触发判断的原句和位置。在这个例子中，综合月薪不参与固定底薪比较。两份明确底薪相差 **3000 元**。求职者可以整理追问清单，或只把选定的片段交给就业指导老师复核。

![职镜实际运行截图，展示三份材料和可定位的原文](docs/images/report.png)

## 先体验一次

Windows 运行包需安装 **Java 17 和 MySQL Server 8**，包含 `java.exe`、`mysqld.exe`、`mysql.exe` 与 `mysqladmin.exe`。运行包已经包含编译好的前端和后端。首次使用请完整解压至可写目录，不要同时运行两个副本。

1. 双击 **启动职镜.cmd**，等待浏览器打开 [本机首页](http://127.0.0.1:18200/)。服务仅监听本机。
2. 点击 **学生端**，打开「星桥科技 · Java 后端开发工程师」。查看固定月薪、入职费用和试用期，点击「定位原文」或「整理追问清单」。
3. 从头像菜单 **另开老师演示端**。回到学生端「申请复核」，检查片段后提交。老师端回复后，学生看到「查看新回复」。
4. 双击 **查看演示数据.cmd**，按回车刷新。窗口直接查询独立 MySQL，只显示演示账号的编号、版本和计数。
5. 演示结束双击 **停止职镜.cmd**。数据保存在本目录隐藏的 `.local` 中。不要上传或分享它。

本地演示使用共享身份和虚构材料，只在首次创建演示账号时加入三个案例。建议用[四份可导入的虚构材料](examples/说明.md)演示修改和删除，保留首页案例。试用时不要输入真实合同、证件、私聊或商业机密。

## 两个角色怎样配合

| 学生端 · 手机网页 / 电脑 | 老师端 · 复核工作台 |
| --- | --- |
| 粘贴文字、导入文件、校正识别结果、遮盖隐私 | 查看学生主动分享的片段与问题 |
| 核对三份材料，定位原句，选择问题并编辑消息 | 按待处理和已回复分类，提交书面建议 |
| 申请或撤回复核，记录核实结果，修订、删除和打印报告 | 学生撤回或删除后，工作台同步移除对应分享 |

<p>
  <img src="docs/images/mobile-report.png" alt="手机核对报告" width="30%">
  <img src="docs/images/mobile-drawer.png" alt="手机证据详情" width="30%">
  <img src="docs/images/mobile-questions.png" alt="手机追问清单" width="30%">
</p>

文件通过浏览器内的 PDF.js 和 Tesseract.js 读取。支持 TXT、PNG、JPG、WebP 和 PDF，单个文件不超过 12 MB，PDF 最多 12 页。提交报告会把编辑后的文字发给服务端并存入 MySQL。老师端无法调取学生的完整原始材料。自动遮盖只覆盖部分常见格式，请手工检查。

系统使用可解释规则核对固定月薪、实习日薪、入职费用、试用期、工作城市、休息制度、薪资月数和社保起缴。不需要外部 AI 密钥。复杂条款和 OCR 都可能出错，提示用于辅助沟通，无法判定企业是否诈骗或合同是否合法。

## 从源代码运行

Git 仓库不含 JAR 和数据库。除上面的本地环境外，源码构建还需 JDK 17、Maven 3.9、Node.js 22.13+ 或 24 LTS、npm 和可访问依赖仓库的网络。Windows PowerShell 下执行以下命令。

```powershell
git clone https://github.com/Aspigss/offer-check.git
Set-Location offer-check
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File scripts/Build.ps1
.\启动职镜.cmd
```

构建脚本先用 npm 锁文件安装依赖并打包 Vue，再运行 Java 单元测试，将前端资源放入 `backend/target/offer-check.jar`。本地脚本在 `127.0.0.1:23386` 启动独立 MySQL，不需要修改电脑已有的 3306 服务或密码。调试前端时保持后端启动，执行 `npm.cmd --prefix frontend run dev`，使用 [Vite 本机入口](http://127.0.0.1:5181/)。

修改源码后，先停止旧应用，再重新运行构建脚本和启动脚本。已有 JAR 不会自动重编译。安装 Chrome 后可以执行完整验证。

```powershell
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File scripts/Verify.ps1
```

集成测试使用本机独立演示库并回滚测试事务。浏览器测试新建自己的虚构记录，结束时删除。不要把验证脚本指向正式环境。

### 重新分发

需要为后续版本生成压缩包时，在已提交的干净仓库里重新运行构建脚本，再用 Python 3.10 或更高版本执行 `python scripts/package_release.py ../release`。目标应为仓库外的新目录。脚本只采用 Git 跟踪的源码和已打包的 JAR，输出 Windows ZIP、Linux 服务包及 SHA-256 清单。可以用 `--guide` 指定额外随 Windows 包附带的本地 PDF。运行应用本身不需要 Python。

## 演示、设计与部署

| 资料 | 用途 |
| --- | --- |
| [课程验收](docs/课程验收.md) | 演示步骤、数据库变化、Git 回滚和常见提问 |
| [技术设计](docs/技术设计.md) | 架构、表关系、接口、规则与权限 |
| [测试与毕业设计](docs/测试与毕业设计.md) | 实测记录、可重跑的离线评测及后续研究设计 |
| [界面与交互](docs/界面与交互.md) | 实际界面、移动适配、样式与素材 |
| [部署与备份](deploy/README.md) | Linux Docker Compose、可选 HTTPS、备份恢复和跨网验收 |

本地版与服务器部署包分别面向课堂演示和后续上线。手机上的 `127.0.0.1` 指向手机自己。公网服务器启用 HTTPS 后，学生和老师才能通过实际站点地址完成不同网络的访问验收。
