/**
 * Pure geometry helpers for magnetic grid snapping, alignment guides,
 * and reserved steering/pedal touch-zone enforcement.
 */

export function snapToGrid(value, gridSize = 16) {
    const g = Math.max(4, gridSize || 16);
    return Math.round(value / g) * g;
}

export function computeAlignmentGuides(movingRect, siblingRects = [], canvasBounds = { width: 1200, height: 700 }, threshold = 6, gridSize = 16) {
    let snappedX = snapToGrid(movingRect.x, gridSize);
    let snappedY = snapToGrid(movingRect.y, gridSize);
    const guides = [];

    const mLeft = movingRect.x;
    const mCx = movingRect.x + movingRect.w / 2;
    const mRight = movingRect.x + movingRect.w;
    const mTop = movingRect.y;
    const mCy = movingRect.y + movingRect.h / 2;
    const mBottom = movingRect.y + movingRect.h;

    const xTargets = [canvasBounds.width / 2];
    const yTargets = [canvasBounds.height / 2];
    for (const s of siblingRects) {
        xTargets.push(s.x, s.x + s.w / 2, s.x + s.w);
        yTargets.push(s.y, s.y + s.h / 2, s.y + s.h);
    }

    let bestDx = threshold + 1;
    let bestXGuide = null;
    for (const tx of xTargets) {
        for (const [anchor, offset] of [[mLeft, 0], [mCx, movingRect.w / 2], [mRight, movingRect.w]]) {
            const d = Math.abs(anchor - tx);
            if (d < bestDx) {
                bestDx = d;
                snappedX = Math.round(tx - offset);
                bestXGuide = tx;
            }
        }
    }
    if (bestXGuide !== null && bestDx <= threshold) {
        guides.push({ axis: 'x', pos: bestXGuide });
    }

    let bestDy = threshold + 1;
    let bestYGuide = null;
    for (const ty of yTargets) {
        for (const [anchor, offset] of [[mTop, 0], [mCy, movingRect.h / 2], [mBottom, movingRect.h]]) {
            const d = Math.abs(anchor - ty);
            if (d < bestDy) {
                bestDy = d;
                snappedY = Math.round(ty - offset);
                bestYGuide = ty;
            }
        }
    }
    if (bestYGuide !== null && bestDy <= threshold) {
        guides.push({ axis: 'y', pos: bestYGuide });
    }

    snappedX = Math.max(0, Math.min(Math.max(0, canvasBounds.width - movingRect.w), snappedX));
    snappedY = Math.max(0, Math.min(Math.max(0, canvasBounds.height - movingRect.h), snappedY));

    return { snappedX, snappedY, guides };
}

export function rectsOverlap(a, b) {
    return a.x < b.x + b.w && a.x + a.w > b.x && a.y < b.y + b.h && a.y + a.h > b.y;
}

export function isInsideReservedZone(clientX, clientY, reservedElements = []) {
    for (const el of reservedElements) {
        if (!el || typeof el.getBoundingClientRect !== 'function') continue;
        const r = el.getBoundingClientRect();
        if (clientX >= r.left && clientX <= r.right && clientY >= r.top && clientY <= r.bottom) {
            return true;
        }
    }
    return false;
}
