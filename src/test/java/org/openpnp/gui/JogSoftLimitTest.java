/*
 * Copyright (C) 2026 JanFellner <53753460+JanFellner@users.noreply.github.com>
 *
 * This file is part of OpenPnP.
 *
 * OpenPnP is free software: you can redistribute it and/or modify it under the terms of the GNU
 * General Public License as published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * OpenPnP is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even
 * the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General
 * Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with OpenPnP. If not, see
 * <http://www.gnu.org/licenses/>.
 *
 * For more information about OpenPnP visit http://openpnp.org
 */

package org.openpnp.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

public class JogSoftLimitTest {
    private static final double EPS = 1e-9;

    @Test
    public void notJoggedAxisIsUnchanged() {
        assertEquals(10.0, JogControlsPanel.limitJog(0, 10.0, 10.0, 5.0), EPS);
    }

    @Test
    public void withinLimitsMovesFullIncrement() {
        assertEquals(20.0, JogControlsPanel.limitJog(1, 10.0, 20.0, 20.0), EPS);
        assertEquals(0.0, JogControlsPanel.limitJog(-1, 10.0, 0.0, 0.0), EPS);
    }

    @Test
    public void roundOffIsIgnored() {
        assertEquals(20.0, JogControlsPanel.limitJog(1, 10.0, 20.0, 20.0 + 1e-9), EPS);
    }

    @Test
    public void stopsAtHighLimit() {
        // At 295, jog +10, limit 300: move to 300 instead of refusing.
        assertEquals(300.0, JogControlsPanel.limitJog(1, 295.0, 305.0, 300.0), EPS);
    }

    @Test
    public void stopsAtLowLimit() {
        // At 3, jog -10, limit 0: move to 0 instead of refusing.
        assertEquals(0.0, JogControlsPanel.limitJog(-1, 3.0, -7.0, 0.0), EPS);
    }

    @Test
    public void atLimitDoesNotMove() {
        assertEquals(300.0, JogControlsPanel.limitJog(1, 300.0, 310.0, 300.0), EPS);
    }

    @Test
    public void beyondLimitNeverMovesBackwards() {
        // Already slightly beyond the high limit, jogging further: stay, don't jump back.
        assertEquals(300.5, JogControlsPanel.limitJog(1, 300.5, 310.5, 300.0), EPS);
        // Same at the low limit.
        assertEquals(-0.5, JogControlsPanel.limitJog(-1, -0.5, -10.5, 0.0), EPS);
    }
}
