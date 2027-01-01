// JS common to the app card viewers (reviewer, previewer and template previewer)
// Ignore bridgeCommand
bridgeCommand = function () {};

// https://github.com/ankitects/anki/blob/2d4de33cf3160342c4c704c294e643c3e11071b1/ts/reviewer/index.ts#L32
globalThis.ankiPlatform = "ankidroid";

// Dark and Black: ankidroid.css gives the Card the app's ground and text colour. What it cannot
// say in CSS is done here, before the Card is painted.
(() => {
    if (!document.documentElement.classList.contains("night-mode")) return;
    const qa = document.getElementById("qa");

    /** Where a selector list names only a night class of the body, such as ".nightMode" */
    const BARE_NIGHT_CLASS = /(^|, )(?=\.(?:nightMode|night_mode|ankidroid_dark_mode)(?:,|$))/g;

    /** Reads a Card Template's ".nightMode" as "body.nightMode", so that it wins over ankidroid.css */
    function raiseNightRules(sheet) {
        let rules;
        try {
            rules = sheet.cssRules ?? [];
        } catch {
            return; // from another site
        }
        for (const rule of rules) {
            const raised = rule.selectorText?.replace(BARE_NIGHT_CLASS, "$1body");
            if (raised !== rule.selectorText) rule.selectorText = raised;
            // what it imports, or what is in a block such as @media
            raiseNightRules(rule.styleSheet ?? rule);
        }
    }

    const CLEAR = "rgba(0, 0, 0, 0)";
    const SAMPLE = 64;
    const sampled = new WeakMap();

    /** Whether a picture has a clear ground and ink that a dark page hides more than a white one */
    function isDarkInkOnClearGround(img) {
        const canvas = document.createElement("canvas");
        canvas.width = canvas.height = SAMPLE;
        const context = canvas.getContext("2d", { willReadFrequently: true });
        context.imageSmoothingQuality = "medium"; // keeps thin lines
        context.drawImage(img, 0, 0, SAMPLE, SAMPLE);
        const { data } = context.getImageData(0, 0, SAMPLE, SAMPLE);
        let ink = 0;
        let dark = 0;
        let light = 0;
        for (let i = 0; i < data.length; i += 4) {
            const [red, green, blue, alpha] = data.subarray(i, i + 4);
            // Relative luminance, with a gamma of 2. Below 0.1 the contrast with a dark page is under
            // 3:1, and above 0.3 the contrast with a white one is.
            const luminance =
                (0.2126 * red ** 2 + 0.7152 * green ** 2 + 0.0722 * blue ** 2) / 255 ** 2;
            ink += alpha;
            if (luminance < 0.1) dark += alpha;
            if (luminance > 0.3) light += alpha;
        }
        return ink < 0.75 * 255 * SAMPLE ** 2 && dark > light && dark > 0.1 * ink;
    }

    /** Keeps light paper behind such a picture, unless the template gives it a ground or a filter. */
    function keepInkReadable(img) {
        if (!img.naturalWidth || sampled.get(img) === img.currentSrc) return;
        sampled.set(img, img.currentSrc);
        img.classList.remove("hayaki-on-paper");
        if (/\.jpe?g$/i.test(img.currentSrc) || getComputedStyle(img).filter !== "none") return;
        for (let element = img; element !== document.body; element = element.parentElement) {
            const { backgroundColor, backgroundImage } = getComputedStyle(element);
            if (backgroundColor !== CLEAR || backgroundImage !== "none") return;
        }
        try {
            img.classList.toggle("hayaki-on-paper", isDarkInkOnClearGround(img));
        } catch {
            // a picture from another site cannot be read
        }
    }

    new MutationObserver(() => {
        for (const { sheet } of qa.querySelectorAll("style, link")) {
            if (sheet) raiseNightRules(sheet);
        }
        qa.querySelectorAll("img").forEach(keepInkReadable);
    }).observe(qa, { childList: true });

    // Pictures and imported style sheets that arrive later
    qa.addEventListener(
        "load",
        ({ target }) => {
            if (target.sheet) raiseNightRules(target.sheet);
            if (target instanceof HTMLImageElement) keepInkReadable(target);
        },
        true,
    );
})();
