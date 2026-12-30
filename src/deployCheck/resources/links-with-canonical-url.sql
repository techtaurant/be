SELECT COALESCE(json_agg(link), '[]')
FROM (
    SELECT l.id, l.url, l.canonical_url,
           array_remove(array_agg(u.id ORDER BY u.id), NULL) AS company_ids
    FROM links l
    LEFT JOIN user_links ul ON ul.link_id = l.id
    LEFT JOIN users u ON u.id = ul.user_id AND u.role = 'COMPANY'
    GROUP BY l.id, l.url, l.canonical_url
) link;
