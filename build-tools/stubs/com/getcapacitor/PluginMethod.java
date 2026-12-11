// Compile-only stub matching com.getcapacitor.PluginMethod in GRIT-AXIOM-Theme.apk.
package com.getcapacitor;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

@Retention(RetentionPolicy.RUNTIME)
public @interface PluginMethod {
    String returnType() default "promise";
}
