import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/foundation.dart';
import 'package:geolocator/geolocator.dart';
import 'package:nodi_shared/nodi_shared.dart';

typedef Json = Map<String, dynamic>;

class DispatchScreen extends StatefulWidget {
  const DispatchScreen(
      {super.key, required this.api, this.positions, this.live});
  final LiveClient? live;
  final Future<Stream<Position>> Function()? positions;
  final NodiApi api;
  @override
  State<DispatchScreen> createState() => _DispatchState();
}

class _DispatchState extends State<DispatchScreen> {
  Json? state;
  StreamSubscription<Position>? gps;
  Timer? clock;
  Future<void>? sending;
  bool ended = false;
  bool online = false, busy = false, polling = false;
  String? error, gpsError;
  int revision = 0;
  DateTime? last;

  @override
  void initState() {
    super.initState();
    widget.live?.addListener(wake);
    load();
    clock = Timer.periodic(const Duration(seconds: 1), (t) {
      if (!mounted || !online || state?['trip'] != null) return;
      if (t.tick % (widget.live?.connected == true ? 6 : 2) == 0 && !busy)
        load();
      if (state?['offer'] != null) setState(() {});
    });
  }

  @override
  void dispose() {
    widget.live?.removeListener(wake);
    clock?.cancel();
    if (online) unawaited(disconnect());
    super.dispose();
  }

  String explain(Object e) =>
      e is StateError ? e.message : 'Sem ligação. A tentar novamente.';

  void wake() {
    if (mounted && !busy && online && state?['trip'] == null) load();
  }

  Future<void> finish() async {
    await disconnect();
    if (mounted) {
      setState(() {
        ended = false;
        state = null;
      });
      await load();
    }
  }

  Future<void> load() async {
    if (polling) return;
    final key = revision;
    polling = true;
    try {
      final next = await widget.api('GET', 'drivers/me/dispatch');
      if (!mounted || key != revision) return;
      setState(() {
        state = next;
        error = null;
      });
      if (next['trip'] != null && widget.live != null && !online)
        await toggle();
    } catch (e) {
      if (mounted && key == revision)
        setState(() {
          error = explain(e);
        });
    } finally {
      polling = false;
    }
  }

  Future<void> send(Position p) async {
    try {
      final trip = state?['trip'];
      final endpoint = trip == null
          ? 'drivers/me/location'
          : "drivers/me/trips/${trip['id']}/location";
      await widget.api('PUT', endpoint, {
        'lat': p.latitude,
        'lon': p.longitude,
        'observedAt': p.timestamp.toUtc().toIso8601String()
      });
      if (mounted)
        setState(() {
          gpsError = null;
        });
    } catch (e) {
      if (mounted)
        setState(() {
          gpsError = explain(e);
        });
    }
  }

  Future<void> disconnect() async {
    online = false;
    revision++;
    await gps?.cancel();
    gps = null;
    await sending;
    try {
      await widget.api('DELETE', 'drivers/me/location');
    } catch (e) {
      if (mounted)
        setState(() {
          gpsError = 'Sem confirmação. A posição expira em 20 segundos.';
        });
    }
    if (mounted) setState(() {});
  }

  Future<Stream<Position>> devicePositions() async {
    if (!await Geolocator.isLocationServiceEnabled())
      throw StateError('Activa a localização do dispositivo.');
    var permission = await Geolocator.checkPermission();
    if (permission == LocationPermission.denied)
      permission = await Geolocator.requestPermission();
    if (permission != LocationPermission.whileInUse &&
        permission != LocationPermission.always) {
      throw StateError('Permite o acesso à localização para receber pedidos.');
    }

    LocationSettings settings = const LocationSettings(
        accuracy: LocationAccuracy.high, distanceFilter: 0);
    if (defaultTargetPlatform == TargetPlatform.android) {
      settings = AndroidSettings(
          accuracy: LocationAccuracy.high,
          intervalDuration: const Duration(seconds: 4),
          foregroundNotificationConfig: const ForegroundNotificationConfig(
              notificationTitle: 'NODI · Motorista',
              notificationText:
                  'A partilhar a localização para receber pedidos próximos.',
              notificationChannelName: 'Disponibilidade'));
    }
    return Geolocator.getPositionStream(locationSettings: settings);
  }

  Future<void> toggle() async {
    setState(() {
      busy = true;
      gpsError = null;
    });
    try {
      if (online) {
        await disconnect();
        await load();
        return;
      }
      final positions = await (widget.positions ?? devicePositions)();
      if (!mounted) return;
      last = null;
      online = true;
      gps = positions.listen((p) {
        if (!mounted || !online || sending != null) return;
        if (last != null &&
            DateTime.now().difference(last!) < const Duration(seconds: 3))
          return;
        last = DateTime.now();
        sending = send(p).whenComplete(() => sending = null);
      }, onError: (Object e) {
        if (mounted) {
          setState(() {
            gpsError = 'GPS indisponível. Verifica as permissões.';
          });
          unawaited(disconnect());
        }
      });
    } catch (e) {
      online = false;
      gpsError = explain(e);
    } finally {
      if (mounted)
        setState(() {
          busy = false;
        });
    }
  }

  Future<void> respond(String id, String action) async {
    revision++;
    setState(() {
      busy = true;
    });
    try {
      await widget.api('POST', 'drivers/me/offers/$id/$action');
      if (mounted) {
        while (polling && mounted) {
          await Future<void>.delayed(const Duration(milliseconds: 50));
        }
        if (mounted) await load();
      }
    } catch (e) {
      if (mounted)
        setState(() {
          error = explain(e);
        });
    } finally {
      if (mounted)
        setState(() {
          busy = false;
        });
    }
  }

  @override
  Widget build(BuildContext context) {
    final offer = state?['offer'] as Json?;
    final trip = state?['trip'] as Json?;
    final remaining = offer == null
        ? 0
        : (DateTime.parse(offer['expiresAt'])
                    .difference(DateTime.now())
                    .inMilliseconds /
                1000)
            .ceil()
            .clamp(0, 15);
    return Scaffold(
        appBar: AppBar(
            title: const Text('Disponibilidade'),
            actions: [HistoryButton(api: widget.api, driver: true)]),
        body: SafeArea(
            child: ListView(padding: const EdgeInsets.all(20), children: [
          if (trip != null && widget.live != null) ...[
            if (!online && !ended)
              OutlinedButton(
                  onPressed: busy ? null : toggle,
                  child: const Text('Activar localização')),
            TripPanel(
                live: widget.live!,
                trip: trip,
                driver: true,
                onEnded: () {
                  ended = true;
                  unawaited(disconnect());
                },
                onExit: finish),
          ] else if (trip != null) ...[
            const ListTile(
                leading: Icon(Icons.check_circle),
                title: Text('Viagem aceite')),
            Text('Chegada estimada em ${(trip['etaSeconds'] / 60).ceil()} min'),
          ] else if (state != null) ...[
            SwitchListTile(
                title: Text(online
                    ? (state!['online'] ? 'Online' : 'A localizar…')
                    : 'Offline'),
                subtitle: Text(state!['category']),
                value: online,
                onChanged: busy ? null : (_) => toggle()),
            const Text(
                'Enquanto estiveres online, a tua posição será enviada para encontrar passageiros próximos. Sair deste ecrã desliga a disponibilidade.'),
            if (online && offer != null && remaining > 0)
              Card(
                  child: Padding(
                      padding: const EdgeInsets.all(16),
                      child: Column(
                          crossAxisAlignment: CrossAxisAlignment.stretch,
                          children: [
                            Text('Novo pedido · $remaining s',
                                style: Theme.of(context).textTheme.titleLarge),
                            const SizedBox(height: 12),
                            LinearProgressIndicator(value: remaining / 15),
                            const SizedBox(height: 16),
                            Text(
                                'Até à partida: ${(offer['etaSeconds'] / 60).ceil()} min'),
                            Text(
                                'Partida: ${offer['pickupLat']}, ${offer['pickupLon']}'),
                            Text(
                                'Destino: ${offer['destinationLat']}, ${offer['destinationLon']}'),
                            Text(
                                '${(offer['meters'] / 1000).toStringAsFixed(1).replaceAll('.', ',')} km · ${(offer['totalCents'] / 100).toStringAsFixed(2).replaceAll('.', ',')} MZN'),
                            const SizedBox(height: 16),
                            FilledButton(
                                onPressed: busy
                                    ? null
                                    : () => respond(offer['id'], 'accept'),
                                child: const Text('Aceitar')),
                            OutlinedButton(
                                onPressed: busy
                                    ? null
                                    : () => respond(offer['id'], 'decline'),
                                child: const Text('Recusar')),
                          ])))
            else if (online)
              const ListTile(
                  leading: Icon(Icons.radar),
                  title: Text('A aguardar pedidos')),
          ] else if (error == null)
            const LinearProgressIndicator(),
          if (gpsError != null) Text(gpsError!),
          if (error != null) ...[
            Text(error!),
            TextButton(onPressed: load, child: const Text('Actualizar'))
          ],
        ])));
  }
}
