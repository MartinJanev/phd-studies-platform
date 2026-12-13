// Native disclosures work without scripting. Dismiss a menu on outside click or Escape.
for (const group of document.querySelectorAll('.nav-group')) {
    const summary = group.querySelector('summary');
    for (const link of group.querySelectorAll('a')) {
        if (link.pathname !== '/' && (location.pathname === link.pathname ||
                location.pathname.startsWith(link.pathname + '/'))) {
            // Admin shortcuts to students and activities belong to their main section.
            if (!document.querySelector('.nav-group summary.active')) summary.classList.add('active');
            if (location.pathname === link.pathname) link.setAttribute('aria-current', 'page');
        }
    }
    document.addEventListener('click', event => {
        if (!group.contains(event.target) || event.target.closest('a')) group.open = false;
    });
    group.addEventListener('keydown', event => {
        if (event.key === 'Escape' && group.open) {
            group.open = false;
            summary.focus();
        }
    });
    group.addEventListener('focusout', event => {
        if (event.relatedTarget && !group.contains(event.relatedTarget)) group.open = false;
    });
}
