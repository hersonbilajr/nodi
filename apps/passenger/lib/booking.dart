import 'dart:async';
import 'package:flutter/material.dart';
import 'package:nodi_shared/nodi_shared.dart';
import 'places.dart';
import 'estimate.dart';

class Booking extends StatefulWidget {
  const Booking(
      {super.key, required this.api, this.initial, this.quote, this.live});
  final NodiApi api;
  final LiveClient? live;
  final Json? initial;
  final String? quote;
  @override
  State<Booking> createState() => _BookingState();
}

class _BookingState extends State<Booking> {
  Json? trip;
  String? error;
  bool busy = false;
  Timer? timer;
  @override
  void initState() {
    super.initState();
    trip = widget.initial;
    refresh();
  }

  @override
  void dispose() {
    timer?.cancel();
    super.dispose();
  }

  Future<void> refresh() async {
    timer?.cancel();
    setState(() {
      busy = true;
      error = null;
    });
    try {
      final quote = widget.quote;
      if (trip != null) {
        trip = await widget.api('GET', 'trips/${trip!['id']}');
      } else if (quote != null) {
        // The same quote always produces the same key after an uncertain response.
        trip = await widget
            .api('POST', 'trips', {'quoteId': quote, 'requestKey': quote});
      } else {
        trip = (await widget.api('GET', 'trips/current'))['trip'];
      }
    } catch (e) {
      error = explain(e);
      if (trip == null && widget.quote != null && mounted) {
        try {
          trip = (await widget.api('GET', 'trips/current'))['trip'];
          if (trip != null) error = null;
        } catch (_) {/* Keep the original request error. */}
      }
    } finally {
      if (mounted) {
        setState(() {
          busy = false;
        });
        if (widget.live == null && trip?['status'] == 'SEARCHING')
          timer = Timer(Duration(seconds: error == null ? 2 : 5), refresh);
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    if (trip != null && widget.live != null) {
      return Scaffold(
          appBar: AppBar(title: const Text('A minha viagem')),
          body: SafeArea(
              child: ListView(padding: const EdgeInsets.all(16), children: [
            TripPanel(
                live: widget.live!,
                trip: trip!,
                driver: false,
                onExit: () => Navigator.pop(context))
          ])));
    }
    final accepted = trip?['status'] == 'ACCEPTED';
    final title = switch (trip?['status']) {
      'ACCEPTED' => 'Viagem aceite',
      'CANCELLED' => 'Sem motoristas disponíveis',
      'SEARCHING' => 'A procurar motorista',
      _ => busy
          ? 'A consultar o pedido'
          : error == null
              ? 'Sem viagens activas'
              : 'Pedido por confirmar',
    };
    return Scaffold(
        appBar: AppBar(title: const Text('A minha viagem')),
        body: SafeArea(
            child: ListView(padding: const EdgeInsets.all(24), children: [
          const SizedBox(height: 40),
          Icon(
              accepted ? Icons.check_circle_outline : Icons.local_taxi_outlined,
              size: 64,
              color: Theme.of(context).colorScheme.primary),
          const SizedBox(height: 24),
          Semantics(
              liveRegion: true,
              child: Text(title,
                  textAlign: TextAlign.center,
                  style: Theme.of(context).textTheme.headlineSmall)),
          const SizedBox(height: 20),
          if (trip?['status'] == 'SEARCHING' || (busy && trip == null))
            const LinearProgressIndicator(),
          if (trip != null)
            Card(
                child: ListTile(
                    title: Text(meticais(trip!['totalCents'])),
                    subtitle: Text(trip!['category']))),
          if (accepted)
            ListTile(
                leading: const Icon(Icons.person_outline),
                title: Text(trip!['driverName']),
                subtitle: Text(
                    'Chegada estimada em ${(trip!['etaSeconds'] / 60).ceil()} min')),
          if (error != null) ...[
            Text(error!),
            OutlinedButton(
                onPressed: busy ? null : refresh,
                child: const Text('Tentar novamente'))
          ],
          if (trip?['status'] == 'CANCELLED')
            FilledButton(
                onPressed: () => Navigator.pop(context),
                child: const Text('Planear novamente')),
        ])));
  }
}
