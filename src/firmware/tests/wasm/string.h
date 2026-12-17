/*
 * Fichero: string.h
 * Autor: Codigo Norte
 * Descripción: Sustituto mínimo de string.h para compilar las pruebas del firmware a WebAssembly.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */

#pragma once
typedef __SIZE_TYPE__ size_t;
// ----------------------------------------------------------------
//
// dest: , src: , count: N --> memcpy()
//
// ----------------------------------------------------------------
inline void* memcpy(void* dest, const void* src, size_t count) {
  auto d = static_cast<unsigned char*>(dest);
  auto s = static_cast<const unsigned char*>(src);
  for (size_t i = 0; i < count; ++i) d[i] = s[i];
  return dest;
}
