package io.mosavi.android.team

import androidx.fragment.app.Fragment
import io.mosavi.android.service_interface.conversation.TeamConversationService
import com.xiaojinzi.component.anno.ServiceAnno

@ServiceAnno(value = [TeamConversationService::class])
class TeamConversationServiceImpl : TeamConversationService {

    override fun getTeamConversationFragment(): Fragment {
        return TeamConversationFragment.newInstance()
    }
}