package io.mosavi.android.toolkit.camera.fragments

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.findNavController
import androidx.navigation.fragment.findNavController
import io.mosavi.android.base.dialog.PermissionReasonDialog
import io.mosavi.android.base.util.showPermissionDialog
import io.mosavi.android.sdk.util.L
import io.mosavi.android.toolkit.R
import io.mosavi.android.toolkit.databinding.FragmentPermissionBinding
import com.hjq.toast.Toaster
import kotlinx.coroutines.launch

/**
 * This [Fragment] requests permissions and, once granted, it will navigate to the next fragment
 */
class PermissionsFragment : Fragment() {

    companion object {
        private var PERMISSIONS_REQUIRED = arrayOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO
        )

        /** Convenience method used to check if all permissions required by this app are granted */
        fun hasPermissions(context: Context) = PERMISSIONS_REQUIRED.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // add the storage access permission request for Android 9 and below.
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            val permissionList = PERMISSIONS_REQUIRED.toMutableList()
            permissionList.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            PERMISSIONS_REQUIRED = permissionList.toTypedArray()
        }

        if (!hasPermissions(requireContext())) {
            // Request camera-related permissions
            activityResultLauncher.launch(PERMISSIONS_REQUIRED)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return FragmentPermissionBinding.inflate(inflater, container, false).also {
            if (hasPermissions(requireContext())) {
                navigateToCapture()
            } else {
                L.e(
                    PermissionsFragment::class.java.simpleName,
                    "Re-requesting permissions..."
                )
                activityResultLauncher.launch(PERMISSIONS_REQUIRED)
            }
        }.root
    }

    private val activityResultLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { permissions ->
            // Handle Permission granted/rejected
            if (permissions.isEmpty()) {
                return@registerForActivityResult
            }

            var permissionGranted = true
            permissions.entries.forEach {
                if (it.key in PERMISSIONS_REQUIRED && !it.value) {
                    permissionGranted = false
                }
            }
            if (permissionGranted && permissions.isNotEmpty()) {
                navigateToCapture()
                return@registerForActivityResult
            }

            val cameraPermissionGranted = permissions[Manifest.permission.CAMERA] == true
            if (!cameraPermissionGranted) {
                activity?.showPermissionDialog(PermissionReasonDialog.CAMERA) {
                    activity?.finish()
                }
                return@registerForActivityResult
            }

            val audioPermissionGranted = permissions[Manifest.permission.RECORD_AUDIO] == true
            if (!audioPermissionGranted) {
                activity?.showPermissionDialog(PermissionReasonDialog.MICROPHONE) {
                    activity?.finish()
                }
            }
        }

    private fun navigateToCapture() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                requireActivity().findNavController(R.id.fragment_container).navigate(
                    PermissionsFragmentDirections.actionPermissionsToCapture()
                )
            }
        }
    }
}