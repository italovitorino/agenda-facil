-- Serviços pré-cadastrados (RN02). Durações distintas permitem exercitar a regra de conflito (RN04).
INSERT INTO services (name, description, price, duration_minutes) VALUES
    ('Corte de cabelo', 'Corte masculino ou feminino com finalização', 45.00, 30),
    ('Corte e barba',   'Corte de cabelo completo com barba modelada', 70.00, 60),
    ('Coloração',       'Coloração completa com produtos profissionais', 150.00, 90);
