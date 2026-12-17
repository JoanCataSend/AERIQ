/*
 * Fichero: math.h
 * Autor: Codigo Norte
 * Descripción: Sustituto mínimo de math.h para compilar las pruebas del firmware a WebAssembly.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */

#pragma once
#define isfinite(x) __builtin_isfinite(x)
// Only the bounded rounding operation is supplied by the JS test host.
extern "C" long lroundf(float);
// ----------------------------------------------------------------
//
// x: R --> fabsf() --> R
//
// ----------------------------------------------------------------
inline float fabsf(float x) { return __builtin_fabsf(x); }
