// Only simple column tables can be stacked. Preserve complex headers and row spans.
for (const table of document.querySelectorAll('main.container table')) {
    const head = table.tHead;
    if (head?.rows.length !== 1 || table.querySelector('[rowspan], [colspan], table')) continue;
    const labels = Array.from(head.rows[0].cells, cell => cell.textContent.trim());
    if (labels.length < 4) continue;
    const rows = Array.from(table.tBodies).flatMap(body => Array.from(body.rows));
    if (rows.some(row => row.cells.length !== labels.length)) continue;
    for (const row of rows) {
        labels.forEach((label, index) => {
            if (!label) return;
            const cell = row.cells[index];
            cell.dataset.label = label;
            const parts = Array.from(cell.childNodes).filter(node => node.textContent.trim() || node.nodeType === Node.ELEMENT_NODE);
            if (parts.length > 1) cell.classList.add('multi-value');
        });
    }
    table.classList.add('stacked-table');
}
