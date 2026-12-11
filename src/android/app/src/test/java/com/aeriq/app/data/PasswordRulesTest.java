package com.aeriq.app.data;
/*
 * Fichero: PasswordRulesTest.java
 * Autor: Codigo Norte
 * Descripción: Pruebas unitarias de las reglas de contraseña.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class PasswordRulesTest {
    // ----------------------------------------------------------------
    //
    // +
    //         acceptsAStrongPassword() <--
    //
    // ----------------------------------------------------------------
    @Test public void acceptsAStrongPassword() {
        assertEquals(Collections.emptyList(), PasswordRules.missing("Ozono#2026"));
        assertEquals(Collections.emptyList(), PasswordRules.missing("Año-ñu9Z"));
        assertEquals("", PasswordRules.problem("Ozono#2026"));
    }

    // ----------------------------------------------------------------
    //
    // +
    //         rejectsShortPasswords() <--
    //
    // ----------------------------------------------------------------
    @Test public void rejectsShortPasswords() {
        assertEquals(Collections.singletonList(PasswordRules.LENGTH), PasswordRules.missing("Oz#2026"));
    }

    // ----------------------------------------------------------------
    //
    // +
    //         reportsEachMissingRequirement() <--
    //
    // ----------------------------------------------------------------
    @Test public void reportsEachMissingRequirement() {
        assertEquals(Arrays.asList(PasswordRules.UPPER, PasswordRules.SYMBOL), PasswordRules.missing("ozono2026"));
        assertEquals(Arrays.asList(PasswordRules.LOWER, PasswordRules.DIGIT), PasswordRules.missing("OZONO#ABC"));
        assertEquals(PasswordRules.ALL, PasswordRules.missing(""));
        assertTrue(PasswordRules.problem("ozono2026").endsWith("Le falta: una mayúscula y un símbolo (por ejemplo ! ? # @ . -)."));
    }

    // ----------------------------------------------------------------
    //
    // +
    //         spacesAreNotSymbols() <--
    //
    // ----------------------------------------------------------------
    @Test public void spacesAreNotSymbols() {
        assertEquals(Collections.singletonList(PasswordRules.SYMBOL), PasswordRules.missing("Ozono 2026"));
    }
}
