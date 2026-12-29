package so.molfr.somlits.common;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/** Names the requirement a test proves. */
@Retention(RetentionPolicy.RUNTIME)
public @interface Req {
    String[] value();
}
