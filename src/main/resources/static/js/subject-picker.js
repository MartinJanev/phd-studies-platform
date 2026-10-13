/*
 * Two conveniences for the mentor's subject-enrolment screen.
 *
 * 1. SEARCH over the four pickers. The КНИ catalogue alone is 41 courses and the
 *    Информатика one 26, so finding a subject meant scrolling past most of them.
 *    The filter matches code, name and наставник, hides groups that end up empty,
 *    and says so when nothing matches at all.
 *
 * 2. STAY WHERE YOU WERE after Потпиши / Повлечи потпис / Потпиши ги сите. Those
 *    are POST-redirect-GET, so the browser lands at the top of a long page and the
 *    row you just acted on is off-screen. The scroll offset — and whatever was
 *    typed in the search box — are stashed before the form submits and restored on
 *    the way back.
 *
 * WHAT THIS DELIBERATELY IS NOT. It is a convenience layer, not a requirement.
 * With the script blocked or broken every subject stays listed, every button still
 * posts, and the page merely scrolls to the top as it did before. Nothing here
 * filters what the server offers — the pickers already exclude chosen and blocked
 * courses server-side, so hiding a row cannot widen what a mentor may pick.
 *
 * Every visible string comes from data- attributes filled by Thymeleaf from the
 * message bundles. Nothing user-facing is written in here — the i18n rule applies
 * to JavaScript too.
 */
(function () {
    'use strict';

    var SCROLL_KEY = 'phd.subjects.scroll';
    var QUERY_KEY = 'phd.subjects.query';

    // sessionStorage throws in some privacy modes; the page must still work.
    function stash(key, value) {
        try {
            window.sessionStorage.setItem(key, value);
        } catch (e) {
            /* ignore — restoring scroll is a nicety, not a feature */
        }
    }

    function take(key) {
        try {
            var v = window.sessionStorage.getItem(key);
            window.sessionStorage.removeItem(key);
            return v;
        } catch (e) {
            return null;
        }
    }

    function peek(key) {
        try {
            return window.sessionStorage.getItem(key);
        } catch (e) {
            return null;
        }
    }

    document.addEventListener('DOMContentLoaded', function () {
        var root = document.querySelector('[data-subject-picker]');
        if (!root) {
            return;
        }

        var input = root.querySelector('[data-subject-search]');
        var empty = root.querySelector('[data-subject-search-empty]');
        var groups = Array.prototype.slice.call(root.querySelectorAll('[data-subject-group]'));

        // ── 1. Search ────────────────────────────────────────────────────────
        function apply(term) {
            var needle = term.trim().toLowerCase();
            var anyVisible = false;

            groups.forEach(function (group) {
                var shown = 0;
                var rows = group.querySelectorAll('tbody tr');

                Array.prototype.forEach.call(rows, function (row) {
                    // textContent covers code, name, ЕКТС and наставник in one go,
                    // which is what someone typing a surname expects to match.
                    var hit = needle === '' || row.textContent.toLowerCase().indexOf(needle) !== -1;
                    row.hidden = !hit;
                    if (hit) {
                        shown++;
                    }
                });

                // A group whose every row is filtered out is noise, not information.
                group.hidden = shown === 0;
                if (shown > 0) {
                    anyVisible = true;
                }
            });

            if (empty) {
                empty.hidden = anyVisible;
            }
        }

        if (input) {
            input.addEventListener('input', function () {
                apply(input.value);
                stash(QUERY_KEY, input.value);
            });

            // Esc clears, which is what a search box is expected to do.
            input.addEventListener('keydown', function (e) {
                if (e.key === 'Escape' && input.value !== '') {
                    e.preventDefault();
                    input.value = '';
                    apply('');
                    stash(QUERY_KEY, '');
                }
            });

            var carried = peek(QUERY_KEY);
            if (carried) {
                input.value = carried;
                apply(carried);
            }
        }

        // ── 2. Keep the scroll position across POST-redirect-GET ─────────────
        // Captured on submit rather than on unload: unload handlers are unreliable
        // on mobile Safari, and a submit is the only navigation we care about here.
        Array.prototype.forEach.call(document.querySelectorAll('form[method="post"]'), function (form) {
            form.addEventListener('submit', function () {
                stash(SCROLL_KEY, String(window.scrollY || window.pageYOffset || 0));
            });
        });

        var saved = take(SCROLL_KEY);
        if (saved !== null) {
            var y = parseInt(saved, 10);
            if (!isNaN(y) && y > 0) {
                // The browser restores its own scroll on some back-navigations;
                // overriding after layout settles keeps the two from fighting.
                window.requestAnimationFrame(function () {
                    window.scrollTo(0, y);
                });
            }
        }
    });
})();
