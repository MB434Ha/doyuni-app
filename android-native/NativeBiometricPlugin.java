package com.doyunigaza.debts;

import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "NativeBiometric")
public class NativeBiometricPlugin extends Plugin {
  private static final int AUTH = BiometricManager.Authenticators.BIOMETRIC_WEAK;

  @PluginMethod
  public void isAvailable(PluginCall call) {
    JSObject o = new JSObject();
    try {
      int r = BiometricManager.from(getContext()).canAuthenticate(AUTH);
      o.put("available", r == BiometricManager.BIOMETRIC_SUCCESS);
      o.put("code", r);
    } catch (Exception e) {
      o.put("available", false);
      o.put("code", -1);
    }
    call.resolve(o);
  }

  @PluginMethod
  public void authenticate(final PluginCall call) {
    final String title = call.getString("title", "تأكيد الهوية");
    final String subtitle = call.getString("subtitle", "");
    final String negative = call.getString("negativeText", "إلغاء");
    if (getActivity() == null) { call.reject("NO_ACTIVITY"); return; }
    getActivity().runOnUiThread(new Runnable() {
      @Override
      public void run() {
        try {
          FragmentActivity a = (FragmentActivity) getActivity();
          BiometricPrompt.PromptInfo.Builder b = new BiometricPrompt.PromptInfo.Builder()
              .setTitle(title)
              .setNegativeButtonText(negative)
              .setAllowedAuthenticators(AUTH)
              .setConfirmationRequired(false);
          if (subtitle != null && subtitle.length() > 0) b.setSubtitle(subtitle);
          BiometricPrompt prompt = new BiometricPrompt(a,
              ContextCompat.getMainExecutor(getContext()),
              new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                  call.resolve();
                }
                @Override
                public void onAuthenticationError(int code, CharSequence msg) {
                  call.reject(msg == null ? "ERROR" : msg.toString(), String.valueOf(code));
                }
              });
          prompt.authenticate(b.build());
        } catch (Exception e) {
          call.reject("BIO_ERROR");
        }
      }
    });
  }
}
