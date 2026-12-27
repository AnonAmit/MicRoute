# Keep Shizuku UserService, standalone app_process CLI, and AIDL stub for release minification.
-keep class com.microute.android.service.MicRouteUserService { *; }
-keep class com.microute.android.cli.MicRouteCli { *; }
-keep class com.microute.android.IMicRouteUserService { *; }
-keep class com.microute.android.IMicRouteUserService$Stub { *; }
