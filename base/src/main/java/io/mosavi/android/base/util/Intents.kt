package io.mosavi.android.base.util

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Parcelable
import java.io.Serializable

/**
 * Pages within a module can navigate this way
 */
class Intents {
    class Builder {

        private val intent: Intent = Intent()

        fun setClass(context: Context, cls: Class<*>): Builder {
            intent.setClass(context, cls)
            return this
        }

        fun setFlags(flags: Int): Builder {
            intent.flags = flags
            return this
        }

        fun add(fieldName: String?, value: String?): Builder {
            intent.putExtra(fieldName, value)
            return this
        }

        fun add(fieldName: String?, values: Array<CharSequence?>?): Builder {
            intent.putExtra(fieldName, values)
            return this
        }

        fun add(fieldName: String?, value: Int): Builder {
            intent.putExtra(fieldName, value)
            return this
        }

        fun add(fieldName: String?, values: IntArray?): Builder {
            intent.putExtra(fieldName, values)
            return this
        }

        fun add(fieldName: String?, values: BooleanArray?): Builder {
            intent.putExtra(fieldName, values)
            return this
        }

        fun add(fieldName: String?, values: ArrayList<String?>?): Builder {
            intent.putStringArrayListExtra(fieldName, values)
            return this
        }

        fun add(fieldName: String?, value: Array<String>?): Builder {
            intent.putExtra(fieldName, value)
            return this
        }

        fun add(fieldName: String?, value: Serializable?): Builder {
            intent.putExtra(fieldName, value)
            return this
        }

        fun add(fieldName: String?, value: Parcelable?): Builder {
            intent.putExtra(fieldName, value)
            return this
        }

        fun <T : Parcelable?> addParcelableArrayList(
            fieldName: String?,
            data: ArrayList<T>?,
        ): Builder {
            intent.putParcelableArrayListExtra(fieldName, data)
            return this
        }

        fun add(bundle: Bundle?): Builder {
            bundle?.let { intent.putExtras(it) }
            return this
        }

        fun toIntent(): Intent {
            return intent
        }
    }
}