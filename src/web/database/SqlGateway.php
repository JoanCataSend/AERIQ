<?php
/*
 * Fichero: SqlGateway.php
 * Autor: Codigo Norte
 * Descripción: Acceso a MariaDB: consultas parametrizadas y transacciones.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);

require_once __DIR__.'/../server/Logica.php';
require_once __DIR__.'/AeriqQueryCatalog.php';

/**
 * Adaptador SQL compartido: prepara consultas parametrizadas y devuelve filas asociativas.
 * Las reglas de dominio no dependen de la conexión ni de mysqli.
 */
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// sql: Text, params: [ Datos ] --> aeriq_sql() --> mysqli_stmt
//
// ----------------------------------------------------------------
function aeriq_sql(string $sql, array $params = []): mysqli_stmt {
    $statement=conexionBD()->prepare($sql);
    if ($params) {
        $types='';
        foreach ($params as $value) $types.=is_int($value)?'i':(is_float($value)?'d':'s');
        $statement->bind_param($types,...$params);
    }
    $statement->execute();
    return $statement;
}

// ----------------------------------------------------------------
//
// # effects: escribe en la base de datos
// sql: Text, params: [ Datos ] --> aeriq_rows() --> [ Fila ]
//
// ----------------------------------------------------------------
function aeriq_rows(string $sql, array $params = []): array {
    return aeriq_sql($sql,$params)->get_result()->fetch_all(MYSQLI_ASSOC);
}

// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// sql: Text, params: [ Datos ] --> aeriq_one() --> None | Fila
//
// ----------------------------------------------------------------
function aeriq_one(string $sql, array $params = []): ?array {
    return aeriq_rows($sql,$params)[0] ?? null;
}

// ----------------------------------------------------------------
//
// # effects: escribe en la base de datos
// aeriq_transaction_begin()
//
// ----------------------------------------------------------------
function aeriq_transaction_begin(): void {
    conexionBD()->begin_transaction();
}

// ----------------------------------------------------------------
//
// # effects: escribe en la base de datos
// aeriq_transaction_commit()
//
// ----------------------------------------------------------------
function aeriq_transaction_commit(): void {
    conexionBD()->commit();
}

// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// aeriq_transaction_rollback()
//
// ----------------------------------------------------------------
function aeriq_transaction_rollback(): void {
    conexionBD()->rollback();
}

// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// aeriq_last_insert_id() --> N
//
// ----------------------------------------------------------------
function aeriq_last_insert_id(): int {
    return (int)conexionBD()->insert_id;
}
