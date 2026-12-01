-- El cliente puede cancelar su pedido de recogida mientras el taller lo prepara.
-- Ese cierre no tiene revisor del taller, así que se registra con client_cancelled_at.
ALTER TABLE orders ADD COLUMN IF NOT EXISTS client_cancelled_at timestamptz;

ALTER TABLE orders DROP CONSTRAINT IF EXISTS orders_check;
ALTER TABLE orders ADD CONSTRAINT orders_check CHECK (
    (status = 'PENDING' AND reviewed_by IS NULL AND reviewed_at IS NULL AND client_cancelled_at IS NULL)
    OR (status <> 'PENDING' AND reviewed_at IS NOT NULL AND (
        (reviewed_by IS NOT NULL AND client_cancelled_at IS NULL)
        OR (status = 'REJECTED' AND reviewed_by IS NULL AND client_cancelled_at IS NOT NULL)
    ))
);
