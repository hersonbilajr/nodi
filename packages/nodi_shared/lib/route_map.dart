import 'dart:math' as math;
import 'package:flutter/material.dart';
import 'package:maplibre_gl/maplibre_gl.dart';

class RouteMap extends StatefulWidget {
  const RouteMap(
      {super.key,
      this.driver,
      required this.origin,
      required this.destination,
      required this.line,
      required this.onPick});
  final LatLng? driver;
  final LatLng? origin;
  final LatLng? destination;
  final List<LatLng> line;
  final ValueChanged<LatLng> onPick;

  @override
  State<RouteMap> createState() => _RouteMapState();
}

class _RouteMapState extends State<RouteMap> {
  MapLibreMapController? controller;
  bool ready = false;
  Future<void> queue = Future.value();

  @override
  void didUpdateWidget(RouteMap old) {
    super.didUpdateWidget(old);
    if (widget.driver != old.driver ||
        widget.origin != old.origin ||
        widget.destination != old.destination ||
        widget.line != old.line) redraw();
  }

  // Serialize native annotation updates when the user changes points quickly.
  void redraw() {
    if (!ready) return;
    queue = queue.then((_) => draw()).catchError((Object error) {
      if (mounted)
        ScaffoldMessenger.of(context).showSnackBar(const SnackBar(
            content: Text('Não foi possível actualizar o mapa.')));
    });
  }

  Future<void> draw() async {
    if (!mounted) return;
    final map = controller!;
    final origin = widget.origin;
    final destination = widget.destination;
    final line = widget.line;
    await map.clearLines();
    await map.clearCircles();
    if (!mounted) return;
    if (line.length > 1) {
      await map.addLine(
          LineOptions(geometry: line, lineColor: '#145bd7', lineWidth: 5.5));
    }
    for (final p in [origin, destination]) {
      if (p != null && mounted)
        await map.addCircle(CircleOptions(
            geometry: p,
            circleRadius: 8,
            circleStrokeWidth: 3,
            circleStrokeColor: '#ffffff',
            circleColor: p == origin ? '#007969' : '#c44625'));
    }
    if (!mounted) return;
    final car = widget.driver;
    if (car != null) {
      await map.addCircle(CircleOptions(
          geometry: car,
          circleRadius: 10,
          circleStrokeWidth: 3,
          circleStrokeColor: '#ffffff',
          circleColor: '#2457ce'));
    }
    final points = [
      if (car != null) car,
      if (origin != null) origin,
      if (destination != null) destination,
      ...line
    ];
    if (points.isEmpty) return;
    if (points.length == 1 || origin == destination) {
      await map.animateCamera(CameraUpdate.newLatLngZoom(points.first, 15));
      return;
    }
    final lat = points.map((p) => p.latitude);
    final lon = points.map((p) => p.longitude);
    final bounds = LatLngBounds(
        southwest: LatLng(
            lat.reduce(math.min) - 0.0003, lon.reduce(math.min) - 0.0003),
        northeast: LatLng(
            lat.reduce(math.max) + 0.0003, lon.reduce(math.max) + 0.0003));
    await map.animateCamera(CameraUpdate.newLatLngBounds(bounds,
        left: 36, right: 36, top: 42, bottom: 42));
  }

  @override
  Widget build(BuildContext context) => Stack(fit: StackFit.expand, children: [
        MapLibreMap(
          initialCameraPosition:
              const CameraPosition(target: LatLng(-25.953, 32.535), zoom: 11),
          styleString: const String.fromEnvironment('MAP_STYLE',
              defaultValue: 'https://tiles.openfreemap.org/styles/liberty'),
          onMapCreated: (value) {
            controller = value;
          },
          onStyleLoadedCallback: () {
            ready = true;
            redraw();
          },
          onMapClick: (_, point) => widget.onPick(point),
        ),
        const Positioned(
            left: 6,
            bottom: 4,
            child: IgnorePointer(
                child: ColoredBox(
                    color: Color(0xeaffffff),
                    child: Padding(
                        padding:
                            EdgeInsets.symmetric(horizontal: 5, vertical: 2),
                        child: Text(
                            'OpenFreeMap · OpenMapTiles · © OpenStreetMap',
                            style: TextStyle(
                                fontSize: 10, color: Colors.black87)))))),
      ]);
}
