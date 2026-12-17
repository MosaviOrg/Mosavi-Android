package io.mosavi.android.my

import android.app.Application
import com.xiaojinzi.component.anno.ModuleAppAnno
import com.xiaojinzi.component.application.IApplicationLifecycle

@ModuleAppAnno
class MyApp : IApplicationLifecycle {

    override fun onCreate(app: Application) {
        MyModuleNav.register()
    }

    override fun onDestroy() {

    }
}
