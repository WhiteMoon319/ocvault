# ══════════════════════════════════════════════════════════════
# OC 档案库 R8 / ProGuard 规则
#
# ⚠ 上一版这里写的是 `com.yg.ocvault.data.**` —— 那是早就废弃的旧包名。
#   包名换成 com.whitemoon319.ocvault 之后这条规则等于什么都没保住，
#   一旦开 R8，所有 @Serializable 模型的 Companion 会被混淆掉，
#   第一次写库就抛 SerializationException。已按现包名重写。
# ══════════════════════════════════════════════════════════════

-keepattributes *Annotation*, InnerClasses, Signature, Exceptions, EnclosingMethod

# ────────────────────────── kotlinx.serialization ──────────────────────────
# @Serializable 靠编译期生成的 serializer 工作，不走反射，但：
#   - `Companion.serializer()` 是被名字调用的，不能被删/被改
#   - `**$$serializer` 类里持有 descriptor，不能被裁剪
#   - 泛型签名（Signature）丢了就没法在运行时构造 serializer
-dontnote kotlinx.serialization.**
-dontwarn kotlinx.serialization.**

-keepclassmembers @kotlinx.serialization.Serializable class ** {
    *** Companion;
}
-keepclasseswithmembers class ** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.whitemoon319.ocvault.**$$serializer { *; }

# 领域模型保留类名：payload 里存的是字段名 JSON，类名被混淆虽然不影响解码，
# 但排查线上问题时堆栈会完全看不懂，几十个类的名字不值得省。
-keepnames class com.whitemoon319.ocvault.data.model.**

# ────────────────────────────── Room ──────────────────────────────
# Room 的 DAO 实现是注解处理器生成的，不走反射；但 RoomDatabase 子类
# 与 Entity 的构造器在部分路径上仍需保留签名。
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**

# ────────────────────────────── 协程 ──────────────────────────────
# kotlinx-coroutines 自带 consumer rules；这里只补 `-dontwarn` 免得
# 内部引用了可选依赖（如 debug 用的 coroutines-debug）导致构建失败。
-dontwarn kotlinx.coroutines.**

# ────────────────────────────── ViewModel ──────────────────────────────
# `viewModel()` / `ViewModelProvider` 是**反射构造**的：拿类名去找
# `<init>(Application)` 或 `<init>()`。R8 默认会把没人直接 new 的构造器
# 裁掉或改名，结果就是运行时抛
#   Cannot create an instance of class ...VaultViewModel
# 这种崩溃只在 release 包里出现，debug 永远测不出来。
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keepnames class com.whitemoon319.ocvault.ui.VaultViewModel

# ────────────────────────── OkHttp / Okio（M2） ──────────────────────────
# OkHttp 的 TLS 实现里用反射去探测几个**可选**的安全提供者，
# Android 上这些类根本不存在，R8 会当 missing class 报错。
# 这些都不影响功能（没有就走平台自带的 AndroidOpenSSL）。
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# 网络层 DTO 保留类名：解码失败时堆栈里能看出是哪个模型，
# 而不是一律 a.a.a.b
-keepnames class com.whitemoon319.ocvault.data.net.**

# ─────────────────── EncryptedSharedPreferences（M2） ───────────────────
# 底层是 Tink，密钥在 Android Keystore 里，Tink 内部有反射与注册表
-dontwarn com.google.crypto.tink.**
