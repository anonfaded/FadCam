package com.guardanis.applock.services;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import com.guardanis.applock.AppLock;
import com.fadcam.R;
import com.guardanis.applock.utils.CipherGenerator;

import javax.crypto.Cipher;

import androidx.core.content.ContextCompat;

public class FingerprintLockService extends LockService {

    private static final String TAG = "FingerprintLockService";

    public interface AuthenticationDelegate {
        public void onResolutionRequired(int errorCode);
        public void onAuthenticationHelp(int code, CharSequence message);
        /** @deprecated the prompt owns its lifecycle; no signal is exposed to callers. */
        @Deprecated
        void onAuthenticating();
        public void onAuthenticationSuccess();
        public void onAuthenticationFailed(String message);
    }

    private static final String PREF_ENROLLMENT_ALLOWED = "pin__fingerprint_enrollment_allowed";


    @Override
    public boolean isEnrollmentEligible(Context context) {
        boolean eligible = Build.VERSION_CODES.M <= Build.VERSION.SDK_INT
                && context.getResources().getBoolean(R.bool.applock__fingerprint_service_enabled)
                && isHardwarePresent(context);
        Log.d(TAG, "isEnrollmentEligible: " + eligible + ", SDK: " + Build.VERSION.SDK_INT + ", hardware: " + isHardwarePresent(context));
        return eligible;
    }

    public void enroll(Context context, AuthenticationDelegate delegate) {
        authenticate(context, false, delegate);
    }

    public void authenticate(Context context, AuthenticationDelegate delegate) {
        authenticate(context, true, delegate);
    }

    protected void authenticate(Context context, boolean localEnrollmentRequired, AuthenticationDelegate delegate) {
        int errorCode = getRequiredResolutionErrorCode(context, localEnrollmentRequired);

        if (-1 < errorCode) {
            delegate.onResolutionRequired(errorCode);

            return;
        }

        // Should be handled by getRequiredResolutionErrorCode(Context, boolean)
        if (Build.VERSION.SDK_INT <  Build.VERSION_CODES.M)
            return;

        attemptFingerprintManagerAuthentication(context, delegate);
    }

    /**
     * @return the resolvable error code or -1 if there are no issues requiring a resolution
     */
    protected int getRequiredResolutionErrorCode(Context context, boolean localEnrollmentRequired) {
        Log.d(TAG, "Checking biometric requirements. SDK: " + Build.VERSION.SDK_INT);
        if (Build.VERSION.SDK_INT <  Build.VERSION_CODES.M) {
            Log.d(TAG, "SDK version too low for fingerprint");
            return AppLock.ERROR_CODE_SDK_VERSION_MINIMUM;
        }
        if (localEnrollmentRequired && !isEnrolled(context)) {
            Log.d(TAG, "Not locally enrolled");
            return AppLock.ERROR_CODE_FINGERPRINTS_NOT_LOCALLY_ENROLLED;
        }
        // Check enrollment before hardware. Some OEMs report no hardware while the sensor
        // simply has nothing enrolled; showing "missing hardware" there is misleading, and
        // no-enrolled is the actionable case (send the user to Android's enrollment screen).
        androidx.biometric.BiometricManager biometricManager =
                androidx.biometric.BiometricManager.from(context);
        int canAuth = biometricManager.canAuthenticate(
                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK);
        if (canAuth == androidx.biometric.BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) {
            Log.d(TAG, "No biometrics enrolled in system");
            return AppLock.ERROR_CODE_FINGERPRINTS_EMPTY;
        }
        if (!isHardwarePresent(context)) {
            Log.d(TAG, "Fingerprint hardware not present");
            return AppLock.ERROR_CODE_FINGERPRINTS_MISSING_HARDWARE;
        }
        int permFingerprint = ContextCompat.checkSelfPermission(context, Manifest.permission.USE_FINGERPRINT);
        int permBiometric = ContextCompat.checkSelfPermission(context, Manifest.permission.USE_BIOMETRIC);
        Log.d(TAG, "USE_FINGERPRINT permission: " + permFingerprint + ", USE_BIOMETRIC: " + permBiometric);
        if (permFingerprint != PackageManager.PERMISSION_GRANTED && permBiometric != PackageManager.PERMISSION_GRANTED) {
            Log.d(TAG, "Neither USE_FINGERPRINT nor USE_BIOMETRIC permission granted");
            return AppLock.ERROR_CODE_FINGERPRINTS_PERMISSION_REQUIRED;
        }
        return -1;
    }

    protected void attemptFingerprintManagerAuthentication(final Context context, final AuthenticationDelegate delegate) {
        Log.d(TAG, "Starting biometric authentication");

        if (!(context instanceof androidx.fragment.app.FragmentActivity)) {
            // BiometricPrompt needs a host activity to own the prompt lifecycle. Every caller
            // in this app passes one (MainActivity and the lock dialogs are AppCompat based).
            Log.e(TAG, "Context is not a FragmentActivity; cannot show the biometric prompt");
            delegate.onResolutionRequired(AppLock.ERROR_CODE_FINGERPRINTS_MISSING_HARDWARE);
            return;
        }

        androidx.biometric.BiometricPrompt.AuthenticationCallback callback =
                new androidx.biometric.BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationError(int errMsgId, CharSequence errString) {
                Log.d(TAG, "onAuthenticationError: " + errMsgId + ", " + errString);
                // User cancellation is not a hardware problem; surface it as a resolution
                // requirement so the PIN fallback is offered instead of a hard failure.
                if (errMsgId == androidx.biometric.BiometricPrompt.ERROR_USER_CANCELED
                        || errMsgId == androidx.biometric.BiometricPrompt.ERROR_NEGATIVE_BUTTON
                        || errMsgId == androidx.biometric.BiometricPrompt.ERROR_CANCELED) {
                    delegate.onAuthenticationFailed(
                            String.valueOf(errString));
                } else {
                    delegate.onResolutionRequired(R.string.applock__fingerprint_error_unknown);
                }
            }

            @Override
            public void onAuthenticationSucceeded(
                    androidx.biometric.BiometricPrompt.AuthenticationResult result) {
                Log.d(TAG, "onAuthenticationSucceeded");
                notifyEnrolled(context);
                delegate.onAuthenticationSuccess();
            }

            @Override
            public void onAuthenticationFailed() {
                Log.d(TAG, "onAuthenticationFailed");
                delegate.onAuthenticationFailed(
                        context.getString(R.string.applock__fingerprint_error_unrecognized));
            }
        };

        androidx.fragment.app.FragmentActivity activity =
                (androidx.fragment.app.FragmentActivity) context;
        androidx.biometric.BiometricPrompt prompt =
                new androidx.biometric.BiometricPrompt(activity,
                        androidx.core.content.ContextCompat.getMainExecutor(activity), callback);

        androidx.biometric.BiometricPrompt.PromptInfo promptInfo =
                new androidx.biometric.BiometricPrompt.PromptInfo.Builder()
                        .setTitle(context.getString(R.string.applock__settings_title))
                        .setNegativeButtonText(
                                context.getString(R.string.applock__settings_cancel))
                        .setAllowedAuthenticators(
                                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK)
                        .build();

        try {
            Cipher cipher = generateAuthCipher(context, false, 0);
            Log.d(TAG, "Cipher generated for biometric auth");
            prompt.authenticate(promptInfo,
                    new androidx.biometric.BiometricPrompt.CryptoObject(cipher));
            Log.d(TAG, "prompt.authenticate() called");
        } catch (Exception e) {
            Log.e(TAG, "Exception during biometric authentication", e);
            delegate.onResolutionRequired(AppLock.ERROR_CODE_FINGERPRINTS_MISSING_HARDWARE);
        }
    }

    public boolean isHardwarePresent(Context context) {
        return androidx.biometric.BiometricManager.from(context)
                .canAuthenticate(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK)
                != androidx.biometric.BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE;
    }

    @Override
    public boolean isEnrolled(Context context) {
        return AppLock.getInstance(context)
                .getPreferences()
                .getBoolean(PREF_ENROLLMENT_ALLOWED, false);
    }

    protected void notifyEnrolled(Context context) {
        AppLock.getInstance(context)
                .getPreferences()
                .edit()
                .putBoolean(PREF_ENROLLMENT_ALLOWED, true)
                .commit();
    }

    @SuppressLint("NewApi")
    protected Cipher generateAuthCipher(Context context, boolean forceRegenerate, int attempts) throws Exception {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M)
            throw new RuntimeException("generateAuthCipher() not supported before Api 23");

        return new CipherGenerator()
            .generateAuthCipher(context, forceRegenerate, attempts);
    }

    @Override
    public void invalidateEnrollments(Context context) {
        AppLock.getInstance(context)
                .getPreferences()
                .edit()
                .putBoolean(PREF_ENROLLMENT_ALLOWED, false)
                .commit();
    }

    @Override
    public void cancelPendingAuthentications(Context context) {
        // BiometricPrompt owns its own cancellation: it dismisses when the host activity is
        // destroyed, and callers can re-authenticate safely. Nothing to cancel here.
    }
}
