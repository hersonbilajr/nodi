import 'history.dart';
import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:maplibre_gl/maplibre_gl.dart';
import 'package:url_launcher/url_launcher.dart';
import 'route_map.dart';
import 'live.dart';

class TripPanel extends StatefulWidget {
  const TripPanel(
      {super.key,
      required this.live,
      required this.trip,
      required this.driver,
      this.onEnded,
      required this.onExit});
  final LiveClient live;
  final Payload trip;
  final bool driver;
  final VoidCallback onExit;
  final VoidCallback? onEnded;
  @override
  State<TripPanel> createState() => _PanelState();
}

class _PanelState extends State<TripPanel> {
  String get id => widget.trip['id'];
  LiveClient get live => widget.live;
  final message = TextEditingController();
  final history = <Payload>[];
  int cursor = 0;
  bool reading = false, dirty = false;
  String? error, notice;
  Payload? data;
  Timer? poll;
  List<LatLng> line = const [];
  List steps = const [];
  String? routePhase;
  DateTime? lastRoute;
  static const labels = {
    'REQUESTED': 'Pedido registado',
    'SEARCHING': 'A procurar motorista',
    'ACCEPTED': 'Viagem aceite',
    'DRIVER_ARRIVING': 'Motorista a caminho',
    'ARRIVED': 'Motorista no local',
    'IN_PROGRESS': 'Viagem em curso',
    'COMPLETED': 'Viagem concluída',
    'CANCELLED': 'Viagem cancelada'
  };
  static const next = {
    'ACCEPTED': ['DRIVER_ARRIVING', 'A caminho da partida'],
    'DRIVER_ARRIVING': ['ARRIVED', 'Cheguei'],
    'ARRIVED': ['IN_PROGRESS', 'Iniciar viagem'],
    'IN_PROGRESS': ['COMPLETED', 'Terminar viagem']
  };

  @override
  void initState() {
    super.initState();
    live.addListener(wake);
    read();
    poll = Timer.periodic(const Duration(seconds: 6), (_) => read());
  }

  @override
  void dispose() {
    live.removeListener(wake);
    poll?.cancel();
    message.dispose();
    super.dispose();
  }

  void wake() {
    if (!mounted || (live.changed != null && live.changed != id)) return;
    setState(() {});
    read();
  }

  Future<void> read() async {
    if (reading) {
      dirty = true;
      return;
    }
    reading = true;
    try {
      do {
        dirty = false;
        final result = await live.api('GET', 'live/$id?after=$cursor');
        if (!mounted) return;
        final events = result['events'] as List;
        for (final event in events) {
          if (event['id'] <= cursor) continue;
          cursor = event['id'];
          if (event['type'] != 'driver.location') history.add(event);
        }
        if (events.length == 100) dirty = true;
        setState(() {
          data = result;
          error = null;
        });
        if (['COMPLETED', 'CANCELLED'].contains(result['status'])) {
          if (poll?.isActive == true) widget.onEnded?.call();
          poll?.cancel();
        } else if (result['location'] != null) {
          unawaited(route(result));
        }
      } while (dirty && mounted);
    } catch (_) {
      if (mounted)
        setState(() {
          error = 'Sem actualizações. A tentar novamente…';
        });
    } finally {
      reading = false;
    }
  }

  Future<void> route(Payload state) async {
    final phase = state['status'] as String;
    if (phase == 'ARRIVED') return;
    if (routePhase == phase &&
        lastRoute != null &&
        DateTime.now().difference(lastRoute!).inSeconds < 30) return;
    routePhase = phase;
    lastRoute = DateTime.now();
    final target = phase == 'IN_PROGRESS' ? 'destination' : 'pickup';
    try {
      final result = await live.api('POST', 'routes/preview', {
        'origin': {
          'lat': state['location']['lat'],
          'lon': state['location']['lon']
        },
        'destination': {
          'lat': state['${target}Lat'],
          'lon': state['${target}Lon']
        }
      });
      if (!mounted || data?['status'] != phase) return;
      setState(() {
        line = (result['geometry'] as List)
            .map((p) => LatLng(p['lat'], p['lon']))
            .toList();
        steps = result['steps'];
      });
    } catch (_) {
      if (mounted && routePhase == phase)
        setState(() {
          line = const [];
          steps = const [];
        });
    }
  }

  Future<bool> confirm(String title, String detail) async =>
      await showDialog<bool>(
          context: context,
          builder: (context) =>
              AlertDialog(title: Text(title), content: Text(detail), actions: [
                TextButton(
                    onPressed: () => Navigator.pop(context, false),
                    child: const Text('Voltar')),
                FilledButton(
                    onPressed: () => Navigator.pop(context, true),
                    child: const Text('Confirmar')),
              ])) ??
      false;

  Future<void> share(bool revoke) async {
    try {
      final result =
          await live.api(revoke ? 'DELETE' : 'POST', 'live/$id/share');
      if (!revoke) {
        const public = String.fromEnvironment('SHARE_BASE');
        final root = public.isEmpty ? Uri.parse(apiBase).origin : public;
        await Clipboard.setData(
            ClipboardData(text: '$root/#viagem/${result['token']}'));
      }
      if (mounted)
        setState(() {
          notice = revoke
              ? 'Partilha revogada.'
              : 'Ligação copiada. Válida até duas horas ou até ao fim da viagem.';
        });
    } catch (_) {
      if (mounted)
        setState(() {
          notice = 'Não foi possível confirmar a partilha. Tenta novamente.';
        });
    }
  }

  Future<void> sos() async {
    if (!await confirm('Enviar alerta SOS?',
            'Envia um alerta ao painel de teste do NODI. Não contacta serviços de emergência.') ||
        !mounted) return;
    setState(() {
      notice = 'A enviar alerta…';
    });
    try {
      await live.api(
          'POST', 'live/$id/commands', {'nonce': newNonce(), 'action': 'SOS'});
      if (mounted)
        setState(() {
          notice =
              'Alerta registado no NODI. A recepção por uma pessoa ainda não está confirmada.';
        });
    } catch (_) {
      if (mounted)
        setState(() {
          notice =
              'Entrega do alerta não confirmada. Se precisares de ajuda, contacta os serviços de emergência.';
        });
    }
  }

  Future<void> dial(String phone) async {
    try {
      if (await launchUrl(Uri(scheme: 'tel', path: phone))) return;
    } catch (_) {}
    if (mounted)
      setState(() {
        notice = 'Não foi possível abrir o telefone. Número: $phone';
      });
  }

  String money(int cents) =>
      '${(cents / 100).toStringAsFixed(2).replaceAll('.', ',')} MZN';
  void directions() {
    showModalBottomSheet<void>(
        context: context,
        showDragHandle: true,
        builder: (_) => ListView.builder(
            itemCount: steps.length,
            itemBuilder: (_, i) {
              final step = steps[i];
              final action = switch (step['maneuver']) {
                'depart' => 'Partida',
                'arrive' => 'Chegada',
                'roundabout' || 'rotary' => 'Entra na rotunda',
                _ => switch (step['modifier']) {
                    'left' ||
                    'sharp left' ||
                    'slight left' =>
                      'Vira à esquerda',
                    'right' ||
                    'sharp right' ||
                    'slight right' =>
                      'Vira à direita',
                    'uturn' => 'Inverte a marcha',
                    _ => 'Segue em frente'
                  }
              };
              return ListTile(
                  leading: Text('${i + 1}'),
                  title: Text(action),
                  subtitle: Text("${step['street']} · ${step['meters']} m"));
            }));
  }

  @override
  Widget build(BuildContext context) {
    final d = data;
    final status = d?['status'] ?? widget.trip['status'];
    final ended = status == 'COMPLETED' || status == 'CANCELLED';
    final paired = d?['phone'] != null;
    final position = d?['location'];
    final fresh = position != null &&
        DateTime.now()
                .difference(DateTime.parse(position['observedAt']))
                .inSeconds <
            20;
    final action = next[status];
    final waiting = live.pending(id);
    final fee = d?['cancellationQuoteCents'] ?? 0;
    final chats = history.where((e) => e['type'] == 'chat.message');
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      Semantics(
          liveRegion: true,
          child: Text(labels[status] ?? status,
              style: Theme.of(context).textTheme.headlineSmall)),
      Text(
          '${widget.trip['category']} · Estimativa ${money(widget.trip['totalCents'])}'),
      if (!ended)
        Text(live.connected
            ? 'Em directo'
            : 'A restabelecer a ligação em directo…'),
      if (error != null) Text(error!),
      if (waiting)
        const Text('Pedido pendente de confirmação. A repetir se necessário.'),
      if (live.warnings[id] != null) Text(live.warnings[id]!),
      if (notice != null) Semantics(liveRegion: true, child: Text(notice!)),
      const SizedBox(height: 12),
      if (status == 'SEARCHING') const LinearProgressIndicator(),
      if (paired) ...[
        if (!widget.driver && d?['driverName'] != null)
          Text('Motorista: ${d?['driverName']}'),
        SizedBox(
            height: 240,
            child: RouteMap(
                origin: LatLng(d!['pickupLat'], d['pickupLon']),
                destination: LatLng(d['destinationLat'], d['destinationLon']),
                driver: fresh ? LatLng(position['lat'], position['lon']) : null,
                line: fresh && routePhase == status ? line : const [],
                onPick: (_) {})),
        Text(fresh
            ? 'Azul · motorista     Verde · partida     Laranja · destino'
            : 'A aguardar uma posição recente do motorista.'),
        if (fresh && position['etaSeconds'] != null && status != 'ARRIVED')
          Text(
              'Até ${status == 'IN_PROGRESS' ? 'ao destino' : 'à partida'} · ${(position['etaSeconds'] / 60).ceil()} min'),
        if (widget.driver && action != null)
          FilledButton(
              onPressed: waiting ? null : () => live.queue(id, action.first),
              child: Text(action.last)),
        if (fresh && steps.isNotEmpty && routePhase == status)
          TextButton(
              onPressed: directions, child: const Text('Ver instruções')),
        Wrap(spacing: 8, children: [
          OutlinedButton.icon(
              onPressed: () => dial(d['phone']),
              icon: const Icon(Icons.call),
              label: const Text('Ligar')),
          FilledButton.icon(
              style:
                  FilledButton.styleFrom(backgroundColor: Colors.red.shade800),
              onPressed: sos,
              icon: const Icon(Icons.sos),
              label: const Text('Alerta SOS')),
          if (!widget.driver) ...[
            TextButton(
                onPressed: () => share(false),
                child: const Text('Copiar ligação da viagem')),
            TextButton(
                onPressed: () => share(true),
                child: const Text('Revogar partilha')),
          ],
        ]),
        const Divider(),
        Text('Chat da viagem', style: Theme.of(context).textTheme.titleMedium),
        for (final event in chats)
          ListTile(
              dense: true,
              title: Text(event['message']),
              subtitle: Text(event['mine']
                  ? 'Eu'
                  : widget.driver
                      ? 'Passageiro'
                      : 'Motorista')),
        TextField(
            controller: message,
            maxLength: 500,
            decoration: InputDecoration(
                labelText: 'Mensagem',
                suffixIcon: IconButton(
                    tooltip: 'Enviar mensagem',
                    icon: const Icon(Icons.send),
                    onPressed: waiting
                        ? null
                        : () {
                            final value = message.text.trim();
                            if (value.isNotEmpty) {
                              live.queue(id, 'CHAT', message: value);
                              message.clear();
                            }
                          }))),
      ],
      if (d != null && !ended && status != 'IN_PROGRESS')
        OutlinedButton(
            onPressed: waiting
                ? null
                : () async {
                    if (await confirm('Cancelar viagem?',
                            'Taxa de teste: ${money(fee)}. Não há cobrança real.') &&
                        mounted) {
                      await live.queue(id, 'CANCELLED', fee: fee);
                    }
                  },
            child: const Text('Cancelar viagem')),
      if (status == 'CANCELLED')
        Text('Taxa de cancelamento: ${money(d?['cancellationCents'] ?? 0)}'),
      if (ended)
        TextButton.icon(
            icon: const Icon(Icons.receipt_long),
            label: const Text("Pagamento e avaliação"),
            onPressed: () => Navigator.push(
                context,
                MaterialPageRoute(
                    builder: (_) =>
                        HistoryScreen(api: live.api, driver: widget.driver)))),
      if (ended)
        FilledButton(
            onPressed: widget.onExit,
            child: Text(widget.driver
                ? 'Voltar à disponibilidade'
                : 'Planear novamente')),
      ExpansionTile(title: const Text('Estados da viagem'), children: [
        for (final e
            in history.where((e) => e['type'] == 'trip.status_changed'))
          ListTile(
              dense: true,
              title: Text(labels[e['status']] ?? e['status']),
              trailing: Text(
                  TimeOfDay.fromDateTime(DateTime.parse(e['at']).toLocal())
                      .format(context))),
      ]),
    ]);
  }
}
