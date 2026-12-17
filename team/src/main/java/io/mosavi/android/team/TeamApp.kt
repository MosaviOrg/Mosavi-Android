package io.mosavi.android.team

import android.app.Application
import io.mosavi.android.base.manager.RelaySubscribeManager
import io.mosavi.android.team.data.TeamManager
import com.xiaojinzi.component.anno.ModuleAppAnno
import com.xiaojinzi.component.application.IApplicationLifecycle

@ModuleAppAnno
class TeamApp : IApplicationLifecycle {
    override fun onCreate(app: Application) {
        RelaySubscribeManager.addLifecycleListener(TeamManager)
    }

    override fun onDestroy() {
    }
}