-- Reusable indexes for each product-local record table.
CREATE INDEX IF NOT EXISTS kiosko_records_outlet_updated_idx ON kiosko_records(outlet_id, updated_at);
CREATE INDEX IF NOT EXISTS bootik_records_outlet_updated_idx ON bootik_records(outlet_id, updated_at);
CREATE INDEX IF NOT EXISTS zipple_records_outlet_updated_idx ON zipple_records(outlet_id, updated_at);
CREATE INDEX IF NOT EXISTS naxa_services_records_outlet_updated_idx ON naxa_services_records(outlet_id, updated_at);
CREATE INDEX IF NOT EXISTS cotiz_records_outlet_updated_idx ON cotiz_records(outlet_id, updated_at);
CREATE INDEX IF NOT EXISTS loyable_records_outlet_updated_idx ON loyable_records(outlet_id, updated_at);
CREATE INDEX IF NOT EXISTS naxa_hotel_records_outlet_updated_idx ON naxa_hotel_records(outlet_id, updated_at);
