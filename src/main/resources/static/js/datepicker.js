/*
 * A small date picker, so the конкурс dates read dd.MM.yyyy and a year is one click away.
 *
 * WHY THIS EXISTS AT ALL. The form used <input type="date">. A page cannot change how those
 * render — the format follows the browser's locale, and no attribute or stylesheet overrides
 * it — so dd.MM.yyyy was unreachable without replacing the control.
 *
 * WHAT IT DELIBERATELY IS NOT. It does not take over the field. The input stays a plain text
 * input carrying its own name and posting dd.MM.yyyy, which the controller parses with
 * @DateTimeFormat(pattern = "dd.MM.yyyy"). So the calendar is a convenience layer: with this
 * script blocked or broken the form still works by typing, and there is no hidden field to
 * fall out of step with what the user sees.
 *
 * Every visible string comes from data- attributes filled by Thymeleaf from the message
 * bundles. Nothing user-facing is written in here — the i18n rule applies to JavaScript too.
 */
(function () {
    'use strict';

    var PAD = function (n) { return n < 10 ? '0' + n : String(n); };
    var FORMAT = function (d) {
        return PAD(d.getDate()) + '.' + PAD(d.getMonth() + 1) + '.' + d.getFullYear();
    };

    /** dd.MM.yyyy → Date, or null. Strict: rejects 31.02.2030 rather than rolling it over. */
    function parse(value) {
        var m = /^(\d{1,2})\.(\d{1,2})\.(\d{4})$/.exec((value || '').trim());
        if (!m) {
            return null;
        }
        var day = +m[1], month = +m[2], year = +m[3];
        var d = new Date(year, month - 1, day);
        if (d.getFullYear() !== year || d.getMonth() !== month - 1 || d.getDate() !== day) {
            return null;
        }
        return d;
    }

    function labels(input) {
        var split = function (name) { return (input.getAttribute(name) || '').split('|'); };
        return {
            months: split('data-months'),
            // Monday first: the week starts on понеделник here, not Sunday.
            weekdays: split('data-weekdays'),
            today: input.getAttribute('data-today-label') || '',
            outOfRange: input.getAttribute('data-out-of-range-label') || '',
            clear: input.getAttribute('data-clear-label') || ''
        };
    }

    /**
     * The bounds this field must stay inside, from the other deadlines on the form.
     *
     * V1's call_deadline_order_ck requires submission < preliminary < appeal < final <
     * enrollment — strictly, so a neighbouring date is itself out of bounds, not the edge.
     * The chain is walked in both directions to the nearest field that HAS a value, rather
     * than only the immediate neighbour: if appeal is set and preliminary is not, submission
     * is still bounded by appeal minus two days. Filling the form out of order stays possible.
     */
    function bounds(input) {
        var chain = (input.getAttribute('data-chain') || '').split('|').filter(Boolean);
        var index = chain.indexOf(input.id);
        var min = null, max = null;
        if (index < 0) {
            return { min: null, max: null };
        }
        for (var i = 0; i < chain.length; i++) {
            if (i === index) {
                continue;
            }
            var other = document.getElementById(chain[i]);
            var d = other && parse(other.value);
            if (!d) {
                continue;
            }
            var gap = Math.abs(i - index);
            if (i < index) {
                var lower = new Date(d.getFullYear(), d.getMonth(), d.getDate() + gap);
                if (!min || lower > min) { min = lower; }
            } else {
                var upper = new Date(d.getFullYear(), d.getMonth(), d.getDate() - gap);
                if (!max || upper < max) { max = upper; }
            }
        }
        return { min: min, max: max };
    }

    function outOfBounds(date, b) {
        return (b.min && date < b.min) || (b.max && date > b.max);
    }

    function Picker(input) {
        this.input = input;
        this.text = labels(input);
        this.root = null;
        var now = new Date();
        this.minYear = +(input.getAttribute('data-year-min') || (now.getFullYear() - 100));
        this.maxYear = +(input.getAttribute('data-year-max') || (now.getFullYear() + 20));
    }

    Picker.prototype.open = function () {
        if (this.root) {
            return;
        }
        // Land somewhere the user can actually click. Opening on today's month is useless
        // when today is years outside the window the other deadlines leave open — the
        // calendar would show a grid of struck-through days and make them go hunting.
        var selected = parse(this.input.value);
        var limits = bounds(this.input);
        var cursor = selected || new Date();
        if (!selected) {
            if (limits.min && cursor < limits.min) {
                cursor = limits.min;
            } else if (limits.max && cursor > limits.max) {
                cursor = limits.max;
            }
        }
        this.year = cursor.getFullYear();
        this.month = cursor.getMonth();

        this.root = document.createElement('div');
        this.root.className = 'dp';
        this.root.setAttribute('role', 'dialog');
        this.input.parentNode.insertBefore(this.root, this.input.nextSibling);
        this.render();
    };

    Picker.prototype.close = function () {
        if (this.root && this.root.parentNode) {
            this.root.parentNode.removeChild(this.root);
        }
        this.root = null;
    };

    Picker.prototype.render = function () {
        var self = this;
        var selected = parse(this.input.value);
        var limits = bounds(this.input);
        this.root.innerHTML = '';

        var head = document.createElement('div');
        head.className = 'dp-head';

        var prev = document.createElement('button');
        prev.type = 'button';
        prev.className = 'dp-nav';
        prev.textContent = '‹';
        prev.addEventListener('click', function () { self.shift(-1); });

        var months = document.createElement('select');
        months.className = 'dp-month';
        this.text.months.forEach(function (name, i) {
            var o = document.createElement('option');
            o.value = String(i);
            o.textContent = name;
            if (i === self.month) { o.selected = true; }
            months.appendChild(o);
        });
        months.addEventListener('change', function () {
            self.month = +months.value;
            self.render();
        });

        // The point of the whole exercise: a year is one click, not forty presses of an arrow.
        var years = document.createElement('select');
        years.className = 'dp-year';
        for (var y = this.maxYear; y >= this.minYear; y--) {
            var o = document.createElement('option');
            o.value = String(y);
            o.textContent = String(y);
            if (y === this.year) { o.selected = true; }
            years.appendChild(o);
        }
        years.addEventListener('change', function () {
            self.year = +years.value;
            self.render();
        });

        var next = document.createElement('button');
        next.type = 'button';
        next.className = 'dp-nav';
        next.textContent = '›';
        next.addEventListener('click', function () { self.shift(1); });

        head.appendChild(prev);
        head.appendChild(months);
        head.appendChild(years);
        head.appendChild(next);
        this.root.appendChild(head);

        var grid = document.createElement('div');
        grid.className = 'dp-grid';
        this.text.weekdays.forEach(function (w) {
            var c = document.createElement('span');
            c.className = 'dp-wd';
            c.textContent = w;
            grid.appendChild(c);
        });

        var first = new Date(this.year, this.month, 1);
        // getDay() is Sunday-based; shift so Monday is column 0.
        var lead = (first.getDay() + 6) % 7;
        for (var i = 0; i < lead; i++) {
            grid.appendChild(document.createElement('span'));
        }

        var days = new Date(this.year, this.month + 1, 0).getDate();
        var today = new Date();
        for (var d = 1; d <= days; d++) {
            (function (day) {
                var b = document.createElement('button');
                b.type = 'button';
                b.className = 'dp-day';
                b.textContent = String(day);
                if (selected && selected.getFullYear() === self.year
                        && selected.getMonth() === self.month && selected.getDate() === day) {
                    b.className += ' is-selected';
                }
                if (today.getFullYear() === self.year && today.getMonth() === self.month
                        && today.getDate() === day) {
                    b.className += ' is-today';
                }
                // Greyed out rather than hidden: seeing that 20.09 is unavailable, next to an
                // appeal deadline of 15.09, explains the rule better than an error after the fact.
                if (outOfBounds(new Date(self.year, self.month, day), limits)) {
                    b.className += ' is-disabled';
                    b.disabled = true;
                    b.title = self.text.outOfRange;
                }
                b.addEventListener('click', function () {
                    self.input.value = FORMAT(new Date(self.year, self.month, day));
                    self.input.dispatchEvent(new Event('change', { bubbles: true }));
                    self.close();
                });
                grid.appendChild(b);
            })(d);
        }
        this.root.appendChild(grid);

        var foot = document.createElement('div');
        foot.className = 'dp-foot';
        var todayBtn = document.createElement('button');
        todayBtn.type = 'button';
        todayBtn.className = 'dp-link';
        todayBtn.textContent = this.text.today;
        if (outOfBounds(new Date(), limits)) {
            todayBtn.disabled = true;
            todayBtn.className += ' is-disabled';
        }
        todayBtn.addEventListener('click', function () {
            var n = new Date();
            self.input.value = FORMAT(n);
            self.input.dispatchEvent(new Event('change', { bubbles: true }));
            self.close();
        });
        var clearBtn = document.createElement('button');
        clearBtn.type = 'button';
        clearBtn.className = 'dp-link';
        clearBtn.textContent = this.text.clear;
        clearBtn.addEventListener('click', function () {
            self.input.value = '';
            self.input.dispatchEvent(new Event('change', { bubbles: true }));
            self.close();
        });
        foot.appendChild(todayBtn);
        foot.appendChild(clearBtn);
        this.root.appendChild(foot);
    };

    Picker.prototype.shift = function (months) {
        var d = new Date(this.year, this.month + months, 1);
        this.year = d.getFullYear();
        this.month = d.getMonth();
        this.render();
    };

    var open = null;
    function closeOpen() {
        if (open) {
            open.close();
            open = null;
        }
    }

    document.addEventListener('DOMContentLoaded', function () {
        var inputs = document.querySelectorAll('input[data-datepicker]');
        Array.prototype.forEach.call(inputs, function (input) {
            var picker = new Picker(input);
            input.addEventListener('focus', function () {
                if (open !== picker) {
                    closeOpen();
                    open = picker;
                    picker.open();
                }
            });
            input.addEventListener('click', function (e) {
                e.stopPropagation();
                if (open !== picker) {
                    closeOpen();
                    open = picker;
                    picker.open();
                }
            });
            // Typing stays first-class: re-render so the calendar follows what was typed.
            input.addEventListener('input', function () {
                var d = parse(input.value);
                if (d && picker.root) {
                    picker.year = d.getFullYear();
                    picker.month = d.getMonth();
                    picker.render();
                }
            });
        });

        document.addEventListener('click', function (e) {
            if (open && !open.root.contains(e.target) && e.target !== open.input) {
                closeOpen();
            }
        });
        document.addEventListener('keydown', function (e) {
            if (e.key === 'Escape') {
                closeOpen();
            }
        });
    });
})();
