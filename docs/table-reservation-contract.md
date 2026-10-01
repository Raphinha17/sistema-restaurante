# Contrato de mesas y reservas

Este documento registra decisiones de producto aceptadas para mesas y reservas.
No define tablas, endpoints, migraciones ni implementación técnica.

## Objetivo

Definir una única regla operativa para:

- disponibilidad de mesas;
- interacción entre reservas y consumo;
- transiciones de estado;
- asignación de mesas.

## Decisiones aceptadas

### Reservas y disponibilidad

- Una reserva pendiente no bloquea la disponibilidad de una mesa.
- Una reserva confirmada bloquea la mesa únicamente dentro de la ventana temporal definida antes de la hora reservada.
- La ventana de bloqueo será configurable por restaurante.
- El valor inicial recomendado será de 30 minutos antes de la hora reservada.
- Fuera de la ventana de bloqueo, una reserva confirmada se muestra como información operativa, pero no impide asignar la mesa.

### Llegada de clientes sin reserva

- Un cliente sin reserva puede ocupar una mesa reservada si la reserva todavía está fuera de su ventana de bloqueo.
- La disponibilidad mostrada en resumen y tarjetas del mapa debe seguir la misma regla.

### Mesas ocupadas con reserva futura

- Una mesa ocupada puede conservar una reserva futura.
- La reserva futura debe mostrarse como información para operación.
- El consumo actual tiene prioridad mientras la mesa permanezca ocupada.

### Prioridad operativa

- Las decisiones del personal deben respetar las reglas del sistema.
- Los conflictos entre consumo actual y reservas futuras deben ser visibles para el personal.

## Estados de mesa

Estados:

- LIBRE: disponible para asignación.
- OCUPADA: tiene consumo activo.
- SUCIA: requiere limpieza antes de volver a utilizarse.
- RESERVADA: representa una reserva dentro de su ventana de bloqueo.

## Transiciones

Las transiciones deben mantener consistencia entre mesa y reserva:

- LIBRE → OCUPADA.
- LIBRE → RESERVADA cuando una reserva entra en ventana de bloqueo.
- RESERVADA → OCUPADA cuando llega el cliente reservado.
- OCUPADA → SUCIA al finalizar consumo.
- SUCIA → LIBRE después de limpieza.
- Modificar o cancelar una reserva debe recalcular disponibilidad.

## Integridad

No debe existir:

- una tarjeta indicando disponibilidad distinta al resumen;
- una mesa bloqueada por una reserva fuera de ventana;
- una reserva modificada sin validar conflictos;
- una transición que deje mesa y reserva inconsistentes.

## Decisiones abiertas

- Tiempo de tolerancia para clientes con reserva que llegan tarde.
- Liberación automática de reservas vencidas.
- Permisos necesarios para sobrescribir conflictos.
