/**
 * BMB Pure-SVG Orb & Particle Engine
 * Renders animated radial orbs and orbiting nodes using SVG only (no canvas).
 */
(function () {
  const SVG_NS = "http://www.w3.org/2000/svg";

  function svgEl(tag, attrs = {}) {
    const el = document.createElementNS(SVG_NS, tag);
    Object.entries(attrs).forEach(([k, v]) => el.setAttribute(k, String(v)));
    return el;
  }

  function renderHeroSvg(svg) {
    if (!svg) return;
    const size = 320;
    const cx = size / 2;
    const cy = size / 2;
    svg.setAttribute("viewBox", `0 0 ${size} ${size}`);
    svg.replaceChildren();

    const defs = svgEl("defs");
    const coreGrad = svgEl("radialGradient", { id: "bmbCoreGrad", cx: "50%", cy: "50%", r: "50%" });
    coreGrad.append(
      svgEl("stop", { offset: "0%", "stop-color": "#fb923c", "stop-opacity": "0.95" }),
      svgEl("stop", { offset: "38%", "stop-color": "#8b5cf6", "stop-opacity": "0.55" }),
      svgEl("stop", { offset: "72%", "stop-color": "#3b82f6", "stop-opacity": "0.25" }),
      svgEl("stop", { offset: "100%", "stop-color": "#0a0b0f", "stop-opacity": "0" })
    );
    const hlGrad = svgEl("radialGradient", { id: "bmbHighlight", cx: "35%", cy: "30%", r: "45%" });
    hlGrad.append(
      svgEl("stop", { offset: "0%", "stop-color": "#ffffff", "stop-opacity": "0.45" }),
      svgEl("stop", { offset: "100%", "stop-color": "#ffffff", "stop-opacity": "0" })
    );
    defs.append(coreGrad, hlGrad);
    svg.appendChild(defs);

    svg.appendChild(svgEl("circle", { cx, cy, r: 105, fill: "url(#bmbCoreGrad)" }));
    svg.appendChild(svgEl("circle", {
      cx, cy, r: 142, fill: "none", stroke: "rgba(249,115,22,0.22)", "stroke-width": "1.5",
      "stroke-dasharray": "6 6"
    }));
    svg.appendChild(svgEl("circle", {
      cx, cy, r: 118, fill: "none", stroke: "rgba(59,130,246,0.22)", "stroke-width": "1"
    }));
    svg.appendChild(svgEl("circle", { cx: cx - 12, cy: cy - 16, r: 46, fill: "url(#bmbHighlight)" }));

    const particleGroup = svgEl("g");
    svg.appendChild(particleGroup);

    const particles = Array.from({ length: 48 }, (_, idx) => ({
      angle: (idx / 48) * Math.PI * 2,
      radius: 48 + (idx % 7) * 14,
      size: 1.4 + (idx % 4) * 0.65,
      speed: (idx % 2 === 0 ? 1 : -1) * (0.006 + (idx % 5) * 0.0025),
      color: idx % 3 === 0 ? "#fb923c" : idx % 3 === 1 ? "#a78bfa" : "#60a5fa",
      opacity: 0.4 + (idx % 5) * 0.12
    }));

    const nodes = particles.map(p => {
      const circle = svgEl("circle", { r: p.size, fill: p.color, opacity: p.opacity });
      particleGroup.appendChild(circle);
      return { ...p, circle };
    });

    function tick() {
      for (const n of nodes) {
        n.angle += n.speed;
        const x = cx + Math.cos(n.angle) * n.radius;
        const y = cy + Math.sin(n.angle) * n.radius * 0.85;
        n.circle.setAttribute("cx", x.toFixed(2));
        n.circle.setAttribute("cy", y.toFixed(2));
      }
      requestAnimationFrame(tick);
    }
    requestAnimationFrame(tick);
  }

  function renderMiniOrbSvg(svg, idx) {
    if (!svg) return;
    svg.setAttribute("viewBox", "0 0 36 36");
    svg.replaceChildren();
    const gradId = `bmbMiniGrad-${idx}`;
    const defs = svgEl("defs");
    const grad = svgEl("radialGradient", { id: gradId, cx: "40%", cy: "35%", r: "60%" });
    grad.append(
      svgEl("stop", { offset: "0%", "stop-color": "#fb923c", "stop-opacity": "0.95" }),
      svgEl("stop", { offset: "55%", "stop-color": "#8b5cf6", "stop-opacity": "0.7" }),
      svgEl("stop", { offset: "100%", "stop-color": "#3b82f6", "stop-opacity": "0" })
    );
    defs.appendChild(grad);
    svg.appendChild(defs);
    svg.appendChild(svgEl("circle", { cx: 18, cy: 18, r: 16, fill: `url(#${gradId})` }));
    const ring = svgEl("circle", {
      cx: 18, cy: 18, r: 13, fill: "none",
      stroke: "rgba(255,255,255,0.28)", "stroke-width": "1", "stroke-dasharray": "4 4"
    });
    const anim = svgEl("animateTransform", {
      attributeName: "transform", type: "rotate",
      from: "0 18 18", to: "360 18 18", dur: "12s", repeatCount: "indefinite"
    });
    ring.appendChild(anim);
    svg.appendChild(ring);
  }

  renderHeroSvg(document.getElementById("engineSvg"));
  document.querySelectorAll("svg.svg-orb-mini").forEach((svg, idx) => renderMiniOrbSvg(svg, idx));
})();
