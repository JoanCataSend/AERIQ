/*
 * Fichero: stdint.h
 * Autor: Codigo Norte
 * Descripción: Sustituto mínimo de stdint.h para compilar las pruebas del firmware a WebAssembly.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */

#pragma once
typedef __UINT8_TYPE__ uint8_t;
typedef __UINT16_TYPE__ uint16_t;
typedef __UINT32_TYPE__ uint32_t;
typedef __UINT64_TYPE__ uint64_t;
typedef __INT16_TYPE__ int16_t;
