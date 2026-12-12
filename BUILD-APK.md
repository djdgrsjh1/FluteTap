# 怎么把这份源码变成能安装的 APK（不用装开发环境）

全部在浏览器里点完，大约 5 分钟。

---

## 1. 解压

把 `FluteTap-GitHub.zip` 解压到桌面，得到这样一堆东西：

```
README.md
settings.gradle.kts
build.gradle.kts
gradle.properties
app\                 ← 主工程
gradle\              ← Gradle 版本配置
.github\             ← 自动编译脚本（关键，别漏）
```

> 注意：`.github` 这个文件夹是**点**开头的，别以为它是垃圾文件，缺了它就不会自动编译。

---

## 2. 建一个仓库

1. 打开 https://github.com ，注册 / 登录。
2. 右上角 `+` → **New repository**。
3. Repository name 填 `FluteTap`。
4. 选 **Public**（公开仓库的 Actions 编译时长不限制；代码本身没什么敏感的）。
5. 下面的 `Add a README file` 等勾选项**都不用勾**。
6. 点 **Create repository**。

---

## 3. 上传代码（这一步最容易错）

建好仓库后，页面中间有一行小字 **uploading an existing file**，点它。

然后**打开解压出来的那个文件夹，按 Ctrl+A 全选里面的所有文件和文件夹**（README.md、app、gradle、.github …），
直接拖到浏览器的上传区域。

> ❌ 错误做法：把整个 `FluteTap` 文件夹拖进去。
> 那样会变成 `仓库/FluteTap/app/...`，而 GitHub 只在**仓库根目录**找 `.github/workflows`，
> 工作流就不会运行。
> ✅ 正确做法：拖的是 `FluteTap` **里面的内容**，让它直接躺在仓库根目录。

确认列表里能看到 `.github/workflows/build-apk.yml`，然后在下面点 **Commit changes**。

---

## 4. 等它自动编译

1. 点仓库顶部的 **Actions** 标签。
2. 左边选 **build-apk**。
3. 第一次可能会看到一条绿色提示
   *"Workflows aren't being run on this repository"* → 点 **I understand my workflows, go ahead and enable them**。
4. 会出现一条运行记录，黄点是正在跑，一般 **2–5 分钟**变绿勾。

---

## 5. 下载 APK

1. 点进那条绿色的运行记录。
2. 拉到页面最底部，**Artifacts** 区域。
3. 点 **app-debug** 下载 → 得到一个 zip。
4. 解压，里面就是 **app-debug.apk**。

---

## 6. 装到手机

- 把 apk 发到手机（微信文件传输 / QQ / 数据线都行）。
- 点击安装，系统提示"未知来源"时选允许。
- 这个包是 debug 签名，能直接装，不用额外处理。

---

## 如果变红叉（编译失败）

点进那条红色的运行记录 → 左侧 **build** → 展开 **Build debug APK** 这一步 →
把红色报错（尤其是 `e: ` 开头的 Kotlin 错误行）复制出来发给我，我改完你再重新上传即可。

常见原因只有两类：某个 Kotlin 小错误，或者依赖版本问题，都好改。
