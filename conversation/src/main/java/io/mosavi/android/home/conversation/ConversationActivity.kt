package io.mosavi.android.home.conversation

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import androidx.core.graphics.Insets
import androidx.fragment.app.commit
import androidx.lifecycle.lifecycleScope
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.model.eventbus.ConversationBackHomeEvent
import io.mosavi.android.base.util.Intents
import io.mosavi.android.home.R
import io.mosavi.android.home.databinding.ActivityConversationBinding
import io.mosavi.android.home.util.MessageWindowManager
import io.mosavi.android.service_interface.conversation.TeamConversationService
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import com.xiaojinzi.component.impl.Router
import com.xiaojinzi.component.impl.service.service
import kotlinx.coroutines.launch

@RouterAnno(
    path = RouterMap.Conversation.Detail.PATH,
)
class ConversationActivity : BaseActivity<ActivityConversationBinding>() {

    @AttrValueAutowiredAnno
    var pubkey: String? = null

    @AttrValueAutowiredAnno
    var msgId: String? = null

    @AttrValueAutowiredAnno
    var type: Int = RouterMap.Conversation.Detail.Type.NORMAL

    companion object {
        fun intent(
            context: Context,
            pubkey: String?,
            type: Int
        ): Intent {
            return Intents.Builder().setClass(context, ConversationActivity::class.java)
                .add("pubkey", pubkey)
                .add("type", type)
                .toIntent().addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
    }

    override fun obtainViewBinding(): ActivityConversationBinding {
        return ActivityConversationBinding.inflate(layoutInflater)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportFragmentManager.commit(allowStateLoss = true) {
            val teamSvc = TeamConversationService::class.service()
            if (type == RouterMap.Conversation.Detail.Type.TEAM && teamSvc != null) {
                val teamConversationFragment = teamSvc.getTeamConversationFragment()
                replace(R.id.conversation_activity_root, teamConversationFragment)
            } else {
                val conversationFragment = ConversationFragment.newInstance(pubkey, msgId, type)
                replace(R.id.conversation_activity_root, conversationFragment)
            }
        }
        lifecycleScope.launch {
            CoroutineEventBus.subscribe(ConversationBackHomeEvent::class).collect { event ->
                if (event.chatId == pubkey) {
                    Router.with(this@ConversationActivity)
                        .host(RouterMap.App.HOST)
                        .path(RouterMap.App.PATH)
                        .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        .forward()
                }
            }
        }
    }

    override fun canTouchHideInput(): Boolean {
        return false
    }

    override fun getEdge(systemBars: Insets): Insets {
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        MessageWindowManager.setTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }
}