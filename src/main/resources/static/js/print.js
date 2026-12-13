// A button marked data-print prints the page (the записник, A42.5c). No inline handlers.
document.addEventListener('DOMContentLoaded', () => {
    document.querySelectorAll('[data-print]').forEach(b => b.addEventListener('click', () => window.print()));
});
