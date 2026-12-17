<?php
/*
 * Fichero: DomainError.php
 * Autor: Codigo Norte
 * Descripción: Errores de dominio con categoría semántica, sin estados HTTP.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);

class DomainError extends RuntimeException {
    // ----------------------------------------------------------------
    //
    // + message: Text, category: Text, field: None | Text
    //     -->
    //         __construct() --x
    //
    // ----------------------------------------------------------------
    public function __construct(
        string $message,
        public string $category = 'invalid_input',
        public ?string $field = null
    ) {
        parent::__construct($message);
    }
}

/** Nombre histórico conservado para no romper las rutas existentes. */
class AeriqError extends DomainError {}
