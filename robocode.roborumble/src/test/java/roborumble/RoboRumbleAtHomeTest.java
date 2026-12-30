/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package roborumble;


import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;


class RoboRumbleAtHomeTest {

    @Test
    void restartIsTheNumberOfBattles() {
        assertEquals(50, restart("50"));
        assertEquals(50, restart(" 50 "));
        assertEquals(0, restart("0"));
    }

    @Test
    void restartUsesTheDefaultWhenItIsNotANumber() {
        assertEquals(20, RoboRumbleAtHome.getRestart(new Properties()));
        assertEquals(20, restart(""));
        assertEquals(20, restart("  "));
        assertEquals(20, restart("NOT"));
    }

    private static int restart(String value) {
        Properties properties = new Properties();
        properties.setProperty("RESTART", value);
        return RoboRumbleAtHome.getRestart(properties);
    }
}
