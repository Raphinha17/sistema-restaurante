-- Solo para la base descartable restaurante_baseline. Ejecutar una vez tras crear el esquema.
DO $$ BEGIN
  IF current_database() <> 'restaurante_baseline' THEN
    RAISE EXCEPTION 'Esta muestra solo se permite en restaurante_baseline';
  END IF;
END $$;
BEGIN;
INSERT INTO categoria(nombre, tipo, activo)
VALUES ('Bebidas baseline', 'MENU', true), ('Ingredientes baseline', 'INSUMO', true);

INSERT INTO insumo(nombre, unidad_medida, costo_unitario, stock_actual, stock_minimo, activo, categoria_id)
SELECT 'Insumo baseline ' || n, 'unidad', 5, 1000, 10, true,
       (SELECT id FROM categoria WHERE nombre = 'Ingredientes baseline')
FROM generate_series(1, 30) AS n;

INSERT INTO producto(nombre, precio_venta, puntos_otorgados, puntos_precio, activo, es_reventa, categoria_id)
SELECT 'Producto baseline ' || n, 25, 0, 0, true, false,
       (SELECT id FROM categoria WHERE nombre = 'Bebidas baseline')
FROM generate_series(1, 30) AS n;

INSERT INTO receta(cantidad, insumo_id, producto_id)
SELECT 1, i.id, p.id
FROM generate_series(1, 30) AS n
JOIN insumo i ON i.nombre = 'Insumo baseline ' || n
JOIN producto p ON p.nombre = 'Producto baseline ' || n;
COMMIT;
