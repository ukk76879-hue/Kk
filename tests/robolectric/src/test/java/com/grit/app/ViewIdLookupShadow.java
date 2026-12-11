package com.grit.app;

import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadows.ShadowAccessibilityNodeInfo;

/** Resolves findAccessibilityNodeInfosByViewId over the test node tree, as the system does for a window. */
@Implements(AccessibilityNodeInfo.class)
public class ViewIdLookupShadow extends ShadowAccessibilityNodeInfo {
    @RealObject private AccessibilityNodeInfo self;
    @Implementation protected List<AccessibilityNodeInfo> findAccessibilityNodeInfosByViewId(String viewId) {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        collect(self, viewId, out);
        return out;
    }
    private static void collect(AccessibilityNodeInfo n, String id, List<AccessibilityNodeInfo> out) {
        if (n == null) return;
        if (id.equals(n.getViewIdResourceName())) out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), id, out);
    }
}
