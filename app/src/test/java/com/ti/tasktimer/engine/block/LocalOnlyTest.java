package com.ti.tasktimer.engine.block;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LocalOnlyTest {

    private static String codes(String step) throws SpecException {
        XinfaSpec s = XinfaSpec.parse("{\"v\":1,\"id\":\"u\",\"name\":\"n\",\"mode\":\"draft\",\"rev\":0,"
                + "\"triggers\":[{\"id\":\"t1\",\"b\":\"trigger.notification\"}],"
                + "\"steps\":[{\"id\":\"s1\",\"b\":\"data.notification\"}," + step + "]}");
        return new SpecValidator(BlockRegistry.standard(), Integer.MAX_VALUE).validate(s, null).issues.toString();
    }

    @Test
    public void notificationTextStaysOnThePhone() throws SpecException {
        assertFalse(codes("{\"id\":\"s2\",\"b\":\"ui.card\",\"t\":{\"body\":\"{s1.text}\"}}")
                .contains("PRIVATE_STAYS_LOCAL"));
        assertTrue(codes("{\"id\":\"s2\",\"b\":\"write.note\",\"t\":{\"text\":\"{s1.text}\"},\"p\":{\"text\":\"{s1.text}\"}}")
                .contains("PRIVATE_STAYS_LOCAL"));
        assertTrue(codes("{\"id\":\"s2\",\"b\":\"ui.chat\",\"prompt\":\"看看 {s1.text}\"}")
                .contains("PRIVATE_STAYS_LOCAL"));
    }
}
