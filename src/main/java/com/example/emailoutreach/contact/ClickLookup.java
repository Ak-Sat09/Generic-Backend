package com.example.emailoutreach.contact;

import java.util.Collection;
import java.util.Map;
import java.util.Set;

/** Which tracked links each contact really clicked (bot clicks left out). */
public interface ClickLookup {

    /** @return email to link names, e.g. "kumud@theifoa.com" -> [COUPON, RESUME]; emails with no clicks are absent */
    Map<String, Set<String>> realClicks(Collection<String> emails);
}
