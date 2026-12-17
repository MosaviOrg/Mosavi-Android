# ------------------------ Componentization framework: suppress warnings ----------------------
-dontwarn com.xiaojinzi.component.**
# Don't obfuscate any classes or interfaces in this package
-keep class com.xiaojinzi.component.** {*;}
-keep interface com.xiaojinzi.component.** {*;}
# Keep annotated classes from being obfuscated
-keep @com.xiaojinzi.component.anno.InterceptorAnno class * {*;}
-keep @com.xiaojinzi.component.anno.GlobalInterceptorAnno class * {*;}
-keep @com.xiaojinzi.component.anno.ConditionalAnno class * {*;}
-keep @com.xiaojinzi.component.anno.FragmentAnno class * {*;}
-keep @com.xiaojinzi.component.anno.ServiceAnno class * {*;}
-keep @com.xiaojinzi.component.anno.support.ComponentGeneratedAnno class * {*;}
-keep @com.xiaojinzi.component.anno.router.RouterApiAnno interface * {*;}
# Keep the generated Router API
-keep class **.**RouterApiGenerated {*;}
# User-defined or generated classes in other packages should not be obfuscated
-keep class * implements com.xiaojinzi.component.impl.RouterInterceptor{*;}
-keep class * implements com.xiaojinzi.component.support.IBaseLifecycle{*;}
-keep class * implements com.xiaojinzi.component.application.IApplicationLifecycle{*;}
-keep class * implements com.xiaojinzi.component.application.IComponentApplication{*;}
-keep class * implements com.xiaojinzi.component.support.Inject{*;}
-keepclasseswithmembers class * {
    @com.xiaojinzi.component.anno.AttrValueAutowiredAnno <fields>;
}
# ------------------------ Componentization framework: suppress warnings ----------------------