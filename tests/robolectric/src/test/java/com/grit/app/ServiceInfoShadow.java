package com.grit.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAccessibilityService;

/** Keeps the service info that the system would hold for a connected accessibility service. */
@Implements(AccessibilityService.class)
public class ServiceInfoShadow extends ShadowAccessibilityService {
    private AccessibilityServiceInfo info;
    @Implementation protected AccessibilityServiceInfo getServiceInfo() { return info; }
    @Implementation protected void setServiceInfo(AccessibilityServiceInfo i) { info = i; }
}
