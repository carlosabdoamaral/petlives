 SELECT id, name, price, discount, quantity, created_at FROM store_item_tb ORDER BY created_at;

-- Itens filtrados por valor
SELECT id, name, price, discount, quantity, created_at
FROM store_item_tb
WHERE
    price between 20 and 30;

-- Itens com desconto
SELECT id, name, price, discount, quantity, created_at
FROM store_item_tb
WHERE discount > 0
ORDER BY price;

-- Itens sem desconto
SELECT id, name, price, discount, quantity, created_at
FROM store_item_tb
WHERE discount = 0.0
ORDER BY price;

-- Itens filtrados por nome
SELECT id, name, price, discount, quantity, created_at
FROM store_item_tb
WHERE name like '%Col%'
ORDER BY price;

-- Buy
SELECT id, quantity > 0 as can_buy FROM store_item_tb WHERE id = '48453664-644b-4b6a-bebb-5ccd0337078a';
INSERT INTO store_transaction_tb(id_account, id_item, status) values ('id_account', 'id_item', 'PENDING');
UPDATE store_transaction_tb SET status = 'IN_PROGRESS' WHERE id = 'xyz';
UPDATE store_item_tb SET quantity = quantity - 1 WHERE id = '';
UPDATE store_transaction_tb SET status = 'SUCCESS' WHERE id = 'xyz';

