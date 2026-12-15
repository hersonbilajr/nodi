import 'dart:async';
import 'package:flutter/material.dart';
import 'package:geolocator/geolocator.dart';
import 'package:maplibre_gl/maplibre_gl.dart';
import 'package:nodi_shared/nodi_shared.dart';
import 'estimate.dart';
import 'booking.dart';
import 'places.dart';
import 'route_map.dart';

class Planner extends StatefulWidget {
  final NodiApi api;
  final LiveClient? live;
  const Planner({super.key, required this.api, this.live});
  @override
  State<Planner> createState() => _PlannerState();
}

class _PlannerState extends State<Planner> with WidgetsBindingObserver {
  Place? origin, destination;
  bool pickingOrigin = true, locating = false, loading = false;
  String coupon = '';
  int revision = 0;
  Json? estimate;
  List<LatLng> line = const [];
  String? selected, message;
  Timer? expiry;
  final scroll = ScrollController();

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) restoreTrip();
    });
  }

  Future<void> restoreTrip() async {
    try {
      final current = await widget.api('GET', 'trips/current');
      if (!mounted) return;
      if (current['trip'] != null) {
        await showBooking(current['trip'], null);
        return;
      }
    } catch (e) {
      if (mounted)
        setState(() {
          message = explain(e);
        });
    }
    if (mounted && revision == 0) locate();
  }

  Future<void> showBooking(Json? trip, String? quote) async {
    await Navigator.push<void>(
        context,
        MaterialPageRoute(
            builder: (_) => Booking(
                api: widget.api,
                live: widget.live,
                initial: trip,
                quote: quote)));
    if (!mounted) return;
    expiry?.cancel();
    setState(() {
      estimate = null;
      selected = null;
    });
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    expiry?.cancel();
    scroll.dispose();
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed && estimate != null) checkExpiry();
  }

  void checkExpiry() {
    expiry?.cancel();
    final remaining =
        DateTime.parse(estimate!['expiresAt']).difference(DateTime.now());
    if (remaining > Duration.zero) {
      expiry = Timer(remaining, checkExpiry);
    } else {
      setState(() {
        estimate = null;
        selected = null;
        message = 'A estimativa expirou. Volta a calcular.';
      });
    }
  }

  void change(bool start, Place place) {
    expiry?.cancel();
    setState(() {
      revision++;
      locating = loading = false;
      estimate = null;
      selected = message = null;
      line = const [];
      if (start) {
        origin = place;
      } else {
        destination = place;
      }
      pickingOrigin = origin == null;
    });
  }

  Future<void> pick(bool start) async {
    final place = await Navigator.push<Place>(
        context,
        MaterialPageRoute(
            builder: (_) => PlacePicker(
                api: widget.api,
                title: start ? 'Partida' : 'Destino',
                onMap: () => setState(() {
                      revision++;
                      locating = loading = false;
                      pickingOrigin = start;
                      message = null;
                    }))));
    if (mounted && place != null) change(start, place);
  }

  Future<void> locate() async {
    final key = ++revision;
    setState(() {
      locating = true;
      message = null;
      loading = false;
    });
    try {
      if (!await Geolocator.isLocationServiceEnabled())
        throw StateError('Activa a localização ou escolhe a partida no mapa.');
      var permission = await Geolocator.checkPermission();
      if (!mounted || key != revision) return;
      if (permission == LocationPermission.denied)
        permission = await Geolocator.requestPermission();
      if (permission != LocationPermission.always &&
          permission != LocationPermission.whileInUse) {
        throw StateError(
            'Sem acesso à localização. Escolhe a partida no mapa ou permite o acesso nas definições.');
      }
      if (!mounted || key != revision) return;
      final p = await Geolocator.getCurrentPosition(
          locationSettings: const LocationSettings(
              accuracy: LocationAccuracy.high,
              timeLimit: Duration(seconds: 12)));
      if (mounted && key == revision)
        change(
            true, Place('Localização actual', LatLng(p.latitude, p.longitude)));
    } catch (e) {
      if (mounted && key == revision)
        setState(() {
          locating = false;
          pickingOrigin = true;
          message = e is StateError
              ? e.message
              : 'GPS indisponível. Escolhe a partida no mapa.';
        });
    }
  }

  Future<void> favorite(bool start, Place place) async {
    String label = place.label.characters.take(100).toString();
    final name = await showDialog<String>(
        context: context,
        builder: (context) => AlertDialog(
                title: const Text('Guardar favorito'),
                content: TextFormField(
                    initialValue: label,
                    maxLength: 100,
                    autofocus: true,
                    decoration:
                        const InputDecoration(labelText: 'Nome do local'),
                    onChanged: (value) => label = value),
                actions: [
                  TextButton(
                      onPressed: () => Navigator.pop(context),
                      child: const Text('Cancelar')),
                  FilledButton(
                      onPressed: () {
                        if (label.trim().isNotEmpty)
                          Navigator.pop(context, label.trim());
                      },
                      child: const Text('Guardar')),
                ]));
    if (!mounted || name == null) return;
    try {
      final saved = Place.parse(await widget.api(
          'POST', 'me/favorites', {'label': name, 'point': place.position}));
      if (!mounted || (start ? origin : destination) != place) return;
      setState(() {
        if (start) {
          origin = saved;
        } else {
          destination = saved;
        }
      });
      ScaffoldMessenger.of(context)
          .showSnackBar(const SnackBar(content: Text('Favorito guardado.')));
    } catch (e) {
      if (mounted)
        setState(() {
          message = explain(e);
        });
    }
  }

  Future<void> calculate() async {
    final key = ++revision;
    expiry?.cancel();
    setState(() {
      loading = true;
      message = null;
      estimate = null;
      selected = null;
    });
    try {
      final data = await widget.api('POST', 'quotes', {
        if (coupon.isNotEmpty) 'coupon': coupon,
        'origin': origin!.position,
        'destination': destination!.position
      });
      if (!mounted || key != revision) return;
      final points = (data['route']['geometry'] as List)
          .map((p) => coordinates(p))
          .toList();
      setState(() {
        line = points;
        estimate = data;
        selected = data['quotes'][0]['id'];
      });
      checkExpiry();
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted && scroll.hasClients && key == revision)
          scroll.animateTo(
              scroll.position.maxScrollExtent.clamp(0, 145).toDouble(),
              duration: const Duration(milliseconds: 300),
              curve: Curves.easeOut);
      });
    } catch (e) {
      if (mounted && key == revision)
        setState(() {
          message = explain(e);
        });
    } finally {
      if (mounted && key == revision)
        setState(() {
          loading = false;
        });
    }
  }

  Widget field(bool start) {
    final place = start ? origin : destination;
    final label = start ? 'Partida' : 'Destino';
    return ListTile(
      leading: Icon(start ? Icons.trip_origin : Icons.place,
          color: start ? Colors.teal : Colors.deepOrange),
      title: Text(place?.label ?? (start ? 'Onde estás?' : 'Para onde vais?'),
          maxLines: 2, overflow: TextOverflow.ellipsis),
      subtitle: Text(label),
      onTap: () => pick(start),
      trailing: place == null
          ? const Icon(Icons.chevron_right)
          : IconButton(
              tooltip: 'Guardar $label nos favoritos',
              icon: const Icon(Icons.star_outline),
              onPressed: () => favorite(start, place)),
    );
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: const Text('Planear viagem'), actions: [
          HistoryButton(api: widget.api, driver: false),
          IconButton(
              tooltip: 'Viagem actual',
              onPressed: () => showBooking(null, null),
              icon: const Icon(Icons.local_taxi_outlined)),
          IconButton(
              tooltip: 'Usar localização actual',
              onPressed: locating ? null : locate,
              icon: locating
                  ? const SizedBox.square(
                      dimension: 20,
                      child: CircularProgressIndicator(strokeWidth: 2))
                  : const Icon(Icons.my_location)),
        ]),
        body: SafeArea(
            child: Column(children: [
          Expanded(
              flex: 4,
              child: RouteMap(
                  origin: origin?.point,
                  destination: destination?.point,
                  line: line,
                  onPick: (p) => change(
                      pickingOrigin,
                      Place(
                          '${p.latitude.toStringAsFixed(5)}, ${p.longitude.toStringAsFixed(5)}',
                          p)))),
          Expanded(
              flex: 5,
              child: ListView(
                  controller: scroll,
                  padding: const EdgeInsets.fromLTRB(16, 10, 16, 24),
                  children: [
                    Text(
                        pickingOrigin
                            ? 'Toca no mapa para definir a partida'
                            : 'Toca no mapa para definir o destino',
                        textAlign: TextAlign.center),
                    field(true),
                    const Divider(height: 1),
                    field(false),
                    TextField(
                        decoration: const InputDecoration(
                            labelText: 'Cupão (opcional)',
                            prefixIcon: Icon(Icons.local_offer_outlined)),
                        maxLength: 20,
                        enabled: !loading,
                        onChanged: (value) => setState(() {
                              coupon = value.trim().toUpperCase();
                              estimate = null;
                              selected = null;
                              expiry?.cancel();
                            })),
                    if (message != null)
                      Semantics(
                          liveRegion: true,
                          child: Text(message!,
                              style: TextStyle(
                                  color: Theme.of(context).colorScheme.error))),
                    if (loading)
                      const LinearProgressIndicator()
                    else if (estimate != null) ...[
                      EstimatePanel(
                          result: estimate!,
                          selected: selected,
                          onSelect: (id) => setState(() {
                                selected = id;
                              })),
                      const SizedBox(height: 12),
                      FilledButton(
                          onPressed: selected == null || locating
                              ? null
                              : () => showBooking(null, selected),
                          child: const Text('Pedir viagem')),
                    ] else
                      FilledButton(
                          onPressed:
                              origin != null && destination != null && !locating
                                  ? calculate
                                  : null,
                          child: const Text('Calcular estimativa')),
                  ])),
        ])),
      );
}
