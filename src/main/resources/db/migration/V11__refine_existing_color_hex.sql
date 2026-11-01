UPDATE colors SET hex = CASE
    WHEN name ILIKE '%бел%' THEN '#FFFFFF'
    WHEN name ILIKE '%красн%' THEN '#C62828'
    WHEN name ILIKE '%син%' OR name ILIKE '%голуб%' THEN '#1565C0'
    WHEN name ILIKE '%зелён%' OR name ILIKE '%зелен%' THEN '#2E7D32'
    WHEN name ILIKE '%сер%' THEN '#808080'
    WHEN name ILIKE '%бордов%' THEN '#800020'
    WHEN name ILIKE '%фиолет%' THEN '#6A1B9A'
    WHEN name ILIKE '%розов%' THEN '#E91E63'
    WHEN name ILIKE '%оранж%' THEN '#EF6C00'
    WHEN name ILIKE '%жёлт%' OR name ILIKE '%желт%' THEN '#FDD835'
    WHEN name ILIKE '%беж%' THEN '#D7CCC8'
    WHEN name ILIKE '%хаки%' THEN '#78866B'
    ELSE hex
END
WHERE hex = '#808080';
