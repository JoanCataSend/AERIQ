<?php
/*
 * Fichero: AeriqRepository.php
 * Autor: Codigo Norte
 * Descripción: Repositorio del dominio: ejecuta las consultas del catálogo y devuelve filas.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);

require_once __DIR__.'/SqlGateway.php';

final class AeriqRepository {

    // ================================================================
    // BLOQUE · Acceso genérico a la base de datos
    // Este bloque: ejecución de consultas parametrizadas y transacciones, delegadas en SqlGateway.
    // ================================================================
    // ----------------------------------------------------------------
    //
    // # effects: escribe en la base de datos
    // + query: Text, params: [ Datos ]
    //     -->
    //         execute() --x
    //     <--
    // mysqli_stmt
    //
    // ----------------------------------------------------------------
    public static function execute(string $query,array $params=[]): mysqli_stmt { return aeriq_sql($query,$params); }
    // ----------------------------------------------------------------
    //
    // # effects: lee la base de datos
    // + query: Text, params: [ Datos ]
    //     -->
    //         rows() --x
    //     <--
    // [ Fila ]
    //
    // ----------------------------------------------------------------
    public static function rows(string $query,array $params=[]): array { return aeriq_rows($query,$params); }
    // ----------------------------------------------------------------
    //
    // # effects: lee la base de datos
    // + query: Text, params: [ Datos ]
    //     -->
    //         one() --x
    //     <--
    // None | Fila
    //
    // ----------------------------------------------------------------
    public static function one(string $query,array $params=[]): ?array { return aeriq_one($query,$params); }
    // ----------------------------------------------------------------
    //
    // +
    //         lastInsertId() --x
    //     <--
    // N
    //
    // ----------------------------------------------------------------
    public static function lastInsertId(): int { return aeriq_last_insert_id(); }
    // ----------------------------------------------------------------
    //
    // +
    //         begin() --x
    //
    // ----------------------------------------------------------------
    public static function begin(): void { aeriq_transaction_begin(); }
    // ----------------------------------------------------------------
    //
    // +
    //         commit() --x
    //
    // ----------------------------------------------------------------
    public static function commit(): void { aeriq_transaction_commit(); }
    // ----------------------------------------------------------------
    //
    // +
    //         rollback() --x
    //
    // ----------------------------------------------------------------
    public static function rollback(): void { aeriq_transaction_rollback(); }

    // ================================================================
    // BLOQUE · Consultas del dominio
    // Este bloque: cada método ejecuta una consulta del catálogo (AeriqQueryCatalog) y devuelve filas;
    // aquí no hay reglas de negocio.
    // ================================================================
    // ----------------------------------------------------------------
    //
    // + table: Text, id: N, organization_id: N
    //     -->
    //         ownedResource() --x
    //     <--
    // None | Datos | Error{ msg: Text }
    //
    // ----------------------------------------------------------------
    public static function ownedResource(string $table,int $id,int $organizationId): ?array {
        if (!in_array($table,['dispositivos','campanas'],true)) throw new LogicException('Tabla no permitida');
        return self::one(sprintf(AeriqQueryCatalog::OWNED_RESOURCE,$table),[$id,$organizationId]);
    }

    // ----------------------------------------------------------------
    //
    // + ids: [ N ]
    //     -->
    //         requestReplies() --x
    //     <--
    // Datos
    //
    // ----------------------------------------------------------------
    public static function requestReplies(array $ids): array {
        if (!$ids) return [];
        return self::rows(sprintf(AeriqQueryCatalog::REQUEST_REPLIES,implode(',',array_fill(0,count($ids),'?'))),$ids);
    }
    // ----------------------------------------------------------------
    //
    // + ids: [ N ]
    //     -->
    //         requestHistory() --x
    //     <--
    // [ Fila ]
    //
    // ----------------------------------------------------------------
    public static function requestHistory(array $ids): array {
        if (!$ids) return [];
        $query=sprintf(AeriqQueryCatalog::REQUEST_HISTORY,implode(',',array_fill(0,count($ids),'?')));
        return self::rows($query,$ids);
    }

    // ----------------------------------------------------------------
    //
    // + ids: [ N ]
    //     -->
    //         requestObjectives() --x
    //     <--
    // Datos
    //
    // ----------------------------------------------------------------
    public static function requestObjectives(array $ids): array {
        if (!$ids) return [];
        $query=sprintf(AeriqQueryCatalog::REQUEST_OBJECTIVES,implode(',',array_fill(0,count($ids),'?')));
        return self::rows($query,$ids);
    }

    // ----------------------------------------------------------------
    //
    // + ids: [ N ]
    //     -->
    //         requestResults() --x
    //     <--
    // Datos
    //
    // Devuelve los resultados o informes pedidos en cada una de las solicitudes indicadas.
    //
    // ----------------------------------------------------------------
    public static function requestResults(array $ids): array {
        if (!$ids) return [];
        $query=sprintf(AeriqQueryCatalog::REQUEST_RESULTS,implode(',',array_fill(0,count($ids),'?')));
        return self::rows($query,$ids);
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee la base de datos
    // + campaign_id: N, organization_id: N, worker_id: N
    //     -->
    //         myCampaign() --x
    //     <--
    // Datos
    //
    // ----------------------------------------------------------------
    public static function myCampaign(int $campaignId,int $organizationId,int $workerId): array {
        return [
            'campaign'=>self::one(AeriqQueryCatalog::Q_AERIQ_MY_CAMPAIGN_1.AeriqQueryCatalog::UMBRALES_O3.AeriqQueryCatalog::Q_AERIQ_MY_CAMPAIGN_2.AeriqQueryCatalog::ESTADO_CAMPANA.AeriqQueryCatalog::Q_AERIQ_MY_CAMPAIGN_3.AeriqQueryCatalog::JOIN_UMBRALES_O3.AeriqQueryCatalog::Q_AERIQ_MY_CAMPAIGN_4,[$campaignId,$organizationId]),
            'admins'=>self::rows(AeriqQueryCatalog::Q_AERIQ_MY_CAMPAIGN_5,[$campaignId]),
            'sensor'=>self::one(AeriqQueryCatalog::Q_AERIQ_MY_CAMPAIGN_6.AeriqQueryCatalog::BATERIA.AeriqQueryCatalog::Q_AERIQ_MY_CAMPAIGN_7,[$workerId]),
            'readings'=>self::rows(AeriqQueryCatalog::Q_AERIQ_MY_CAMPAIGN_8,[$workerId,$campaignId]),
        ];
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee la base de datos
    // + organization_id: N, worker_id: N
    //     -->
    //         assignments() --x
    //     <--
    // Datos
    //
    // ----------------------------------------------------------------
    public static function assignments(int $organizationId,int $workerId): array {
        return self::rows(AeriqQueryCatalog::Q_AERIQ_ASSIGNMENTS_1.AeriqQueryCatalog::UMBRALES_O3.AeriqQueryCatalog::Q_AERIQ_ASSIGNMENTS_2.AeriqQueryCatalog::BATERIA.AeriqQueryCatalog::Q_AERIQ_ASSIGNMENTS_3.AeriqQueryCatalog::JOIN_UMBRALES_O3.AeriqQueryCatalog::Q_AERIQ_ASSIGNMENTS_4,[$organizationId,$workerId]);
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee la base de datos
    // + organization_id: N, worker_id: N
    //     -->
    //         workerHistory() --x
    //     <--
    // [ Fila ]
    //
    // ----------------------------------------------------------------
    public static function workerHistory(int $organizationId,int $workerId): array {
        return self::rows(AeriqQueryCatalog::Q_AERIQ_WORKER_HISTORY_1.AeriqQueryCatalog::UMBRALES_LECTURA.AeriqQueryCatalog::Q_AERIQ_WORKER_HISTORY_2,[$organizationId,$workerId]);
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee la base de datos
    // + organization_id: N, campaign_scope: None | Z
    //     -->
    //         dashboard() --x
    //     <--
    // Datos
    //
    // ----------------------------------------------------------------
    public static function dashboard(int $organizationId,?int $campaignScope): array {
        $only=static fn(string $column)=>$campaignScope? ' AND '.$column.'='.$campaignScope:'';
        $ref=self::one(AeriqQueryCatalog::Q_AERIQ_DASHBOARD_1);
        return [
            'workers'=>self::rows(AeriqQueryCatalog::Q_AERIQ_DASHBOARD_2.AeriqQueryCatalog::PUEDE_MEDIR.AeriqQueryCatalog::Q_AERIQ_DASHBOARD_3.$only(AeriqQueryCatalog::Q_AERIQ_DASHBOARD_4).AeriqQueryCatalog::Q_AERIQ_DASHBOARD_5,[$organizationId]),
            'campaigns'=>self::rows(AeriqQueryCatalog::Q_AERIQ_DASHBOARD_6.AeriqQueryCatalog::UMBRALES_O3.AeriqQueryCatalog::Q_AERIQ_DASHBOARD_7.AeriqQueryCatalog::CAMPANA_RESUMEN.AeriqQueryCatalog::Q_AERIQ_DASHBOARD_8.AeriqQueryCatalog::ESTADO_CAMPANA.AeriqQueryCatalog::Q_AERIQ_DASHBOARD_9.AeriqQueryCatalog::JOIN_UMBRALES_O3.AeriqQueryCatalog::Q_AERIQ_DASHBOARD_10.$only(AeriqQueryCatalog::Q_AERIQ_DASHBOARD_11).AeriqQueryCatalog::Q_AERIQ_DASHBOARD_12,[$organizationId]),
            'zones'=>self::rows(AeriqQueryCatalog::Q_AERIQ_DASHBOARD_13.($campaignScope?AeriqQueryCatalog::Q_AERIQ_DASHBOARD_14.$campaignScope.AeriqQueryCatalog::Q_AERIQ_DASHBOARD_15:AeriqQueryCatalog::Q_AERIQ_DASHBOARD_16).AeriqQueryCatalog::Q_AERIQ_DASHBOARD_17,[$organizationId]),
            'roles'=>self::rows(AeriqQueryCatalog::Q_AERIQ_DASHBOARD_18,[$campaignScope?'trabajador':'admin_campana']),
            'thresholds'=>['umbral_medio'=>(float)$ref['umbral_medio'],'umbral_alto'=>(float)$ref['umbral_alto']],
            'devices'=>self::rows(AeriqQueryCatalog::Q_AERIQ_DASHBOARD_19.AeriqQueryCatalog::BATERIA.AeriqQueryCatalog::Q_AERIQ_DASHBOARD_20.$only(AeriqQueryCatalog::CAMPANA_ORB).AeriqQueryCatalog::Q_AERIQ_DASHBOARD_21,[$organizationId]),
        ];
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee la base de datos
    // + where: Datos, params: [ Datos ], discarded: B
    //     -->
    //         reportRows() --x
    //     <--
    // [ Fila ]
    //
    // ----------------------------------------------------------------
    public static function reportRows(array $where,array $params,bool $discarded=false): array {
        array_unshift($where,$discarded?AeriqQueryCatalog::REPORT_INVALID_FILTER:AeriqQueryCatalog::REPORT_VALID_FILTER);
        if ($discarded) {
            return self::rows(AeriqQueryCatalog::Q_AERIQ_DISCARDED_1.implode(AeriqQueryCatalog::Q_AERIQ_DISCARDED_2,$where).AeriqQueryCatalog::Q_AERIQ_DISCARDED_3,$params);
        }
        return self::rows(AeriqQueryCatalog::Q_AERIQ_READINGS_1.AeriqQueryCatalog::UMBRALES_LECTURA.AeriqQueryCatalog::Q_AERIQ_READINGS_2.implode(AeriqQueryCatalog::Q_AERIQ_READINGS_3,$where).AeriqQueryCatalog::Q_AERIQ_READINGS_4,$params);
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee la base de datos
    // + mode: Text, hours: N, authorization: Autorizacion, private: B, limit: N
    //     -->
    //         mapMeasurements() --x
    //     <--
    // Datos
    //
    // ----------------------------------------------------------------
    public static function mapMeasurements(string $mode,int $hours,array $authorization,bool $private,int $limit): array {
        $where=[AeriqQueryCatalog::MAP_VALID_FILTER,AeriqQueryCatalog::MAP_OZONE_FILTER,AeriqQueryCatalog::MAP_LATITUDE_FILTER,AeriqQueryCatalog::MAP_LONGITUDE_FILTER,AeriqQueryCatalog::MAP_SOURCE_FILTER];
        $params=[$mode==='simulated'?1:0];
        if (!empty($authorization['organizationId'])) {
            $where[]=AeriqQueryCatalog::MAP_ORG_FILTER;$params[]=(int)$authorization['organizationId'];
            if (!empty($authorization['campaignId'])) {$where[]=AeriqQueryCatalog::MAP_CAMPAIGN_FILTER;$params[]=(int)$authorization['campaignId'];}
            if (!empty($authorization['workerId'])) {$where[]=AeriqQueryCatalog::MAP_WORKER_FILTER;$params[]=(int)$authorization['workerId'];}
        } else $where[]=AeriqQueryCatalog::MAP_PUBLISHED_FILTER;
        if ($hours) $where[]=sprintf(AeriqQueryCatalog::MAP_HOURS_FILTER,$hours);
        $fields=$private?AeriqQueryCatalog::MAP_PRIVATE_FIELDS:'';
        $join=$private?AeriqQueryCatalog::MAP_PRIVATE_JOIN:'';
        $query=AeriqQueryCatalog::MAP_CELL_OPEN.AeriqQueryCatalog::Q_AERIQ_MAP_DATA_1.AeriqQueryCatalog::UMBRALES_O3.$fields.AeriqQueryCatalog::MAP_CELL_RANK.AeriqQueryCatalog::Q_AERIQ_MAP_DATA_2.AeriqQueryCatalog::JOIN_UMBRALES_O3.$join.AeriqQueryCatalog::Q_AERIQ_MAP_DATA_3.implode(AeriqQueryCatalog::Q_AERIQ_MAP_DATA_4,$where).AeriqQueryCatalog::MAP_CELL_CLOSE.$limit;
        return self::rows($query,$params);
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee la base de datos
    // + simulated: B, from: None | Text, to: None | Text, authorization: Autorizacion, box: None | [ R ]_4
    //     -->
    //         assistantCells() --x
    //     <--
    // [ Fila ]
    //
    // Ozono válido agrupado por punto: lo publicado y, si hay autorización, lo de su organización (campaña
    // y operador).
    //
    // ----------------------------------------------------------------
    public static function assistantCells(bool $simulated,?string $from,?string $to,array $authorization,?array $box=null): array {
        $where=[AeriqQueryCatalog::MAP_VALID_FILTER,AeriqQueryCatalog::MAP_OZONE_FILTER,AeriqQueryCatalog::MAP_SOURCE_FILTER];$params=[$simulated?1:0];
        $visible=AeriqQueryCatalog::ASSISTANT_PUBLIC;
        if (!empty($authorization['organizationId'])) {
            $own=[AeriqQueryCatalog::MAP_ORG_FILTER];$params[]=(int)$authorization['organizationId'];
            if (!empty($authorization['campaignId'])) {$own[]=AeriqQueryCatalog::MAP_CAMPAIGN_FILTER;$params[]=(int)$authorization['campaignId'];}
            if (!empty($authorization['workerId'])) {$own[]=AeriqQueryCatalog::MAP_WORKER_FILTER;$params[]=(int)$authorization['workerId'];}
            $visible='('.$visible.' OR ('.implode(AeriqQueryCatalog::Q_AERIQ_MAP_DATA_4,$own).'))';
        }
        $where[]=$visible;
        if ($from!==null) {$where[]=AeriqQueryCatalog::ASSISTANT_FROM;$params[]=$from;}
        if ($to!==null) {$where[]=AeriqQueryCatalog::ASSISTANT_TO;$params[]=$to;}
        // Solo los puntos dentro del recuadro [latMin, latMax, lonMin, lonMax] alrededor de un lugar.
        if ($box!==null) {$where[]=AeriqQueryCatalog::ASSISTANT_NEAR;array_push($params,...array_map('floatval',$box));}
        return self::rows(AeriqQueryCatalog::ASSISTANT_SELECT.AeriqQueryCatalog::UMBRALES_O3.AeriqQueryCatalog::Q_AERIQ_MAP_DATA_2.AeriqQueryCatalog::JOIN_UMBRALES_O3.AeriqQueryCatalog::Q_AERIQ_MAP_DATA_3.implode(AeriqQueryCatalog::Q_AERIQ_MAP_DATA_4,$where).AeriqQueryCatalog::ASSISTANT_GROUP,$params);
    }

    // ----------------------------------------------------------------
    //
    // + criteria: Datos
    //     -->
    //         readingFilters() --x
    //     <--
    // Datos
    //
    // ----------------------------------------------------------------
    public static function readingFilters(array $criteria): array {
        $where=[AeriqQueryCatalog::REPORT_ORG_FILTER,AeriqQueryCatalog::REPORT_MAGNITUDE_FILTER];
        $params=[(int)$criteria['organizationId']];
        if (!empty($criteria['campaignScope'])) {$where[]=AeriqQueryCatalog::REPORT_CAMPAIGN_FILTER;$params[]=(int)$criteria['campaignScope'];}
        if ($criteria['type']!=='all') {$where[]=AeriqQueryCatalog::REPORT_TYPE_FILTER;$params[]=(int)$criteria['type'];}
        if (!empty($criteria['campaign'])) {$where[]=AeriqQueryCatalog::REPORT_CAMPAIGN_FILTER;$params[]=(int)$criteria['campaign'];}
        if (!empty($criteria['device'])) {$where[]=AeriqQueryCatalog::REPORT_DEVICE_FILTER;$params[]=(int)$criteria['device'];}
        if (!empty($criteria['devices'])) {
            $ids=$criteria['devices'];
            $where[]=sprintf(AeriqQueryCatalog::REPORT_DEVICE_IN_FILTER,implode(',',array_fill(0,count($ids),'?')));
            array_push($params,...$ids);
        }
        if (!empty($criteria['zone'])) {$where[]=AeriqQueryCatalog::REPORT_ZONE_FILTER;$params[]=$criteria['zone'];}
        foreach (['from'=>'>=','to'=>'<='] as $key=>$operator) {
            if (!empty($criteria[$key])) {
                $where[]=sprintf(AeriqQueryCatalog::REPORT_DATE_FILTER,$operator);
                $params[]=$criteria[$key].($key==='from'?' 00:00:00.000':' 23:59:59.999');
            }
        }
        return [$where,$params];
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee la base de datos
    // + codes: [ Text ]
    //     -->
    //         objectivesByCode() --x
    //     <--
    // Datos
    //
    // ----------------------------------------------------------------
    public static function objectivesByCode(array $codes): array {
        if (!$codes) return [];
        $query=AeriqQueryCatalog::Q_AERIQ_REQUEST_3.implode(AeriqQueryCatalog::Q_AERIQ_REQUEST_4,array_fill(0,count($codes),AeriqQueryCatalog::Q_AERIQ_REQUEST_5)).AeriqQueryCatalog::Q_AERIQ_REQUEST_6;
        return self::rows($query,$codes);
    }

    // ----------------------------------------------------------------
    //
    // + codes: [ Text ]
    //     -->
    //         resultsByCode() --x
    //     <--
    // Datos
    //
    // Devuelve los resultados activos del catálogo cuyos códigos se indican.
    //
    // ----------------------------------------------------------------
    public static function resultsByCode(array $codes): array {
        if (!$codes) return [];
        return self::rows(sprintf(AeriqQueryCatalog::RESULTS_BY_CODE,implode(',',array_fill(0,count($codes),'?'))),$codes);
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee la base de datos
    // + device_id: N, organization_id: N, campaign_id: None | N
    //     -->
    //         deviceBelongsToCampaign() --x
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public static function deviceBelongsToCampaign(int $deviceId,int $organizationId,?int $campaignId): bool {
        $query=AeriqQueryCatalog::Q_AERIQ_DEVICE_SAVE_1.AeriqQueryCatalog::CAMPANA_ORB.AeriqQueryCatalog::Q_AERIQ_DEVICE_SAVE_2;
        return self::one($query,[$deviceId,$organizationId,$campaignId])!==null;
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee la base de datos
    // + worker_id: N, organization_id: N, campaign_id: N
    //     -->
    //         workerEligibleForCampaign() --x
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public static function workerEligibleForCampaign(int $workerId,int $organizationId,int $campaignId): bool {
        $query=AeriqQueryCatalog::Q_AERIQ_DEVICE_SAVE_3.AeriqQueryCatalog::PUEDE_MEDIR.AeriqQueryCatalog::Q_AERIQ_DEVICE_SAVE_4;
        return self::one($query,[$workerId,$organizationId,$campaignId])!==null;
    }
}
