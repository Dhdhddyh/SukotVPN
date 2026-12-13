import 'dart:async';
import 'dart:math' as math;
import 'dart:ui' as ui;

import 'package:flutter/material.dart';

/// Sukot's atmosphere layer: drifting aurora glows, a faint star field and the
/// signature snowfall. Everything here is pure decoration behind the UI — it
/// ignores pointers, repaints inside its own RepaintBoundary layers and every
/// timer stops when the user turns motion off (or the OS asks for it).
///
/// The snow falls BEHIND the cards and buttons (it is mounted below the page
/// stack in MiliHomeShell), which is what makes it visible through the
/// translucent Bento surfaces instead of hiding the content.

class SukotAtmosphere extends StatefulWidget {
  final bool snow;
  final bool animate;
  final Color accent;
  final Color accent2;
  final bool isLight;

  const SukotAtmosphere({
    super.key,
    required this.snow,
    required this.animate,
    required this.accent,
    required this.accent2,
    required this.isLight,
  });

  @override
  State<SukotAtmosphere> createState() => _SukotAtmosphereState();
}

class _SukotAtmosphereState extends State<SukotAtmosphere> {
  Timer? _timer;
  double _phase = 0;
  bool _twinkle = false;

  @override
  void initState() {
    super.initState();
    _sync();
  }

  @override
  void didUpdateWidget(covariant SukotAtmosphere old) {
    super.didUpdateWidget(old);
    if (old.animate != widget.animate) _sync();
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  void _sync() {
    _timer?.cancel();
    _timer = null;
    if (!widget.animate) return;
    // ~9 fps: slow aurora drift does not need 60 fps, and the cheap tick keeps
    // weak phones cool. The snowfall animates itself with its own controller.
    _timer = Timer.periodic(const Duration(milliseconds: 115), (_) {
      if (!mounted) return;
      setState(() {
        _phase += 0.115;
        if ((_phase * 100).round() % 7 == 0) _twinkle = !_twinkle;
      });
    });
  }

  @override
  Widget build(BuildContext context) {
    final dark = !widget.isLight;
    return IgnorePointer(
      child: Stack(
        fit: StackFit.expand,
        children: [
          if (dark)
            const RepaintBoundary(
              child: CustomPaint(painter: _StarFieldPainter(), size: Size.infinite),
            ),
          // Aurora drift: repaints only this boundary at the slow tick.
          RepaintBoundary(
            child: CustomPaint(
              painter: _AuroraPainter(
                phase: _phase,
                accent: widget.accent,
                accent2: widget.accent2,
                dark: dark,
                twinkle: _twinkle,
              ),
              size: Size.infinite,
              isComplex: true,
              willChange: widget.animate,
            ),
          ),
          if (widget.snow && widget.animate)
            const RepaintBoundary(child: SukotSnowfall()),
        ],
      ),
    );
  }
}

/// Slow, breathing northern-lights blobs: two arcs sweeping across the top,
/// a wide cyan haze and a deep blue field near the bottom.
class _AuroraPainter extends CustomPainter {
  final double phase;
  final Color accent;
  final Color accent2;
  final bool dark;
  final bool twinkle;

  const _AuroraPainter({
    required this.phase,
    required this.accent,
    required this.accent2,
    required this.dark,
    required this.twinkle,
  });

  @override
  void paint(Canvas canvas, Size size) {
    final w = size.width;
    final h = size.height;

    void blob(Offset center, double radius, Color color, double alpha) {
      if (alpha <= 0.004) return;
      final rect = Rect.fromCircle(center: center, radius: radius);
      canvas.drawCircle(
        center,
        radius,
        Paint()
          ..shader = RadialGradient(
            colors: [color.withValues(alpha: alpha), color.withValues(alpha: 0)],
          ).createShader(rect),
      );
    }

    final s = dark ? 1.0 : 0.45;
    final t = phase;
    // Lissajous-style drift: each field wanders on its own slow orbit.
    blob(
      Offset(
        w * (0.24 + 0.10 * math.sin(t * 0.9)),
        h * (0.14 + 0.05 * math.cos(t * 0.7)),
      ),
      w * 0.78,
      accent,
      (twinkle ? 0.155 : 0.13) * s,
    );
    blob(
      Offset(
        w * (0.86 + 0.08 * math.cos(t * 0.6)),
        h * (0.34 + 0.06 * math.sin(t * 0.8)),
      ),
      w * 0.62,
      accent2,
      0.10 * s,
    );
    blob(
      Offset(
        w * (0.42 + 0.14 * math.sin(t * 0.45 + 2.1)),
        h * (0.86 + 0.05 * math.cos(t * 0.55)),
      ),
      w * 0.70,
      Color.lerp(accent, accent2, 0.55)!,
      0.075 * s,
    );
    // A thin bright arc hugging the top edge, like light bending over a dome.
    final arcPaint = Paint()
      ..shader = LinearGradient(
        begin: Alignment.topCenter,
        end: Alignment.bottomCenter,
        colors: [
          accent2.withValues(alpha: 0.10 * s),
          accent2.withValues(alpha: 0),
        ],
      ).createShader(Rect.fromLTWH(0, 0, w, h * 0.22));
    canvas.drawRect(Rect.fromLTWH(0, 0, w, h * 0.22), arcPaint);
  }

  @override
  bool shouldRepaint(_AuroraPainter old) =>
      old.phase != phase ||
      old.twinkle != twinkle ||
      old.dark != dark ||
      old.accent != accent ||
      old.accent2 != accent2;
}

/// Static star dust behind the aurora (dark mode only). Painted once; the
/// RepaintBoundary above keeps scrolling from re-running it.
class _StarFieldPainter extends CustomPainter {
  const _StarFieldPainter();

  @override
  void paint(Canvas canvas, Size size) {
    final rng = math.Random(20261213);
    final paint = Paint()..color = Colors.white;
    final count = (size.width * size.height / 14000).clamp(40, 130).round();
    for (var i = 0; i < count; i++) {
      final x = rng.nextDouble() * size.width;
      final y = rng.nextDouble() * size.height * 0.85;
      final r = 0.4 + rng.nextDouble() * 1.1;
      paint.color = Colors.white.withValues(alpha: 0.05 + rng.nextDouble() * 0.20);
      canvas.drawCircle(Offset(x, y), r, paint);
    }
  }

  @override
  bool shouldRepaint(covariant _StarFieldPainter oldDelegate) => false;
}

/// The snowfall itself: depth-layered flakes drifting down with a gentle sine
/// sway. Deterministic per flake (seeded), so rebuilds never jitter.
class SukotSnowfall extends StatefulWidget {
  final int flakes;
  const SukotSnowfall({super.key, int? flakes}) : flakes = flakes ?? 0;

  @override
  State<SukotSnowfall> createState() => _SukotSnowfallState();
}

class _SukotSnowfallState extends State<SukotSnowfall>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: const Duration(seconds: 16),
  );

  @override
  void initState() {
    super.initState();
    _controller.repeat();
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: _controller,
      builder: (context, _) => CustomPaint(
        painter: _SnowPainter(
          t: _controller.value,
          flakes: widget.flakes,
          seed: 7788,
        ),
        size: Size.infinite,
        isComplex: true,
        willChange: true,
      ),
    );
  }
}

class _Flake {
  final double x;
  final double radius;
  final double speed;
  final double sway;
  final double swaySpeed;
  final double phase;
  final double alpha;

  const _Flake(
    this.x,
    this.radius,
    this.speed,
    this.sway,
    this.swaySpeed,
    this.phase,
    this.alpha,
  );

  factory _Flake.seeded(int i, math.Random rng) => _Flake(
    rng.nextDouble(),
    0.9 + rng.nextDouble() * 2.2,
    0.55 + rng.nextDouble() * 0.75,
    0.012 + rng.nextDouble() * 0.030,
    0.5 + rng.nextDouble() * 1.1,
    rng.nextDouble(),
    0.22 + rng.nextDouble() * 0.55,
  );
}

class _SnowPainter extends CustomPainter {
  final double t;
  final int flakes;
  final int seed;

  const _SnowPainter({
    required this.t,
    required this.flakes,
    required this.seed,
  });

  @override
  void paint(Canvas canvas, Size size) {
    final count = flakes > 0 ? flakes : (size.width / 7.2).clamp(52, 96).round();
    final rng = math.Random(seed);
    final paint = Paint();
    final scale = (size.shortestSide / 420).clamp(0.7, 1.5);
    for (var i = 0; i < count; i++) {
      final f = _Flake.seeded(i, rng);
      final depth = ((f.radius - 0.9) / 2.2).clamp(0.0, 1.0); // 0 far → 1 near
      final y = ((t * f.speed + f.phase) % 1.0) * (size.height + 40) - 24;
      final x =
          (f.x + math.sin((t * 2 * math.pi * f.swaySpeed) + f.phase * 6.28) * f.sway) *
          size.width;
      paint.color = const Color(0xFFDCEBFF).withValues(
        alpha: (f.alpha * (0.45 + 0.55 * depth)).clamp(0.0, 1.0),
      );
      canvas.drawCircle(Offset(x, y), f.radius * scale, paint);
    }
    // A soft ground mist at the bottom so the flakes dissolve into the UI.
    final mist = Paint()
      ..shader = LinearGradient(
        begin: Alignment.bottomCenter,
        end: Alignment.topCenter,
        colors: [
          const Color(0xFF9EC7FF).withValues(alpha: 0.05),
          const Color(0xFF9EC7FF).withValues(alpha: 0),
        ],
      ).createShader(Rect.fromLTWH(0, size.height - 140, size.width, 140));
    canvas.drawRect(Rect.fromLTWH(0, size.height - 140, size.width, 140), mist);
  }

  @override
  bool shouldRepaint(_SnowPainter old) => old.t != t || old.flakes != flakes;
}

/// Pulsing halo rings around a circular control (the hero connect button).
/// Rings breathe outward only while [active]; otherwise one calm static glow.
class GlowPulseRings extends StatefulWidget {
  final Widget child;
  final bool active;
  final bool animate;
  final Color color;

  const GlowPulseRings({
    super.key,
    required this.child,
    required this.active,
    required this.animate,
    required this.color,
  });

  @override
  State<GlowPulseRings> createState() => _GlowPulseRingsState();
}

class _GlowPulseRingsState extends State<GlowPulseRings>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 2400),
  );

  @override
  void initState() {
    super.initState();
    _sync();
  }

  @override
  void didUpdateWidget(covariant GlowPulseRings old) {
    super.didUpdateWidget(old);
    if (old.active != widget.active || old.animate != widget.animate) _sync();
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  void _sync() {
    if (widget.active && widget.animate) {
      _controller.repeat();
    } else {
      _controller.stop();
      _controller.value = 0;
    }
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: _controller,
      builder: (context, child) => CustomPaint(
        painter: _RingsPainter(
          t: _controller.value,
          active: widget.active,
          color: widget.color,
        ),
        child: child,
      ),
      child: widget.child,
    );
  }
}

class _RingsPainter extends CustomPainter {
  final double t;
  final bool active;
  final Color color;

  const _RingsPainter({
    required this.t,
    required this.active,
    required this.color,
  });

  @override
  void paint(Canvas canvas, Size size) {
    final c = size.center(Offset.zero);
    final base = size.shortestSide * 0.22;
    final glow = Paint()
      ..shader = ui.Gradient.radial(
        c,
        base * 1.8,
        [color.withValues(alpha: active ? 0.26 : 0.12), color.withValues(alpha: 0)],
      );
    canvas.drawCircle(c, base * 1.8, glow);
    if (!active) return;
    for (final offset in const [0.0, 0.5]) {
      final p = ((t + offset) % 1.0);
      final r = base * (0.92 + p * 0.95);
      canvas.drawCircle(
        c,
        r,
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = 2.2 * (1 - p)
          ..color = color.withValues(alpha: (0.38 * (1 - p)).clamp(0.0, 1.0)),
      );
    }
  }

  @override
  bool shouldRepaint(_RingsPainter old) =>
      old.t != t || old.active != active || old.color != color;
}
