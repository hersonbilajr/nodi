import 'package:flutter/material.dart';
import 'package:url_launcher/url_launcher.dart';
import 'package:flutter/services.dart';
import 'nodi_shared.dart' show NodiApi;
import 'live.dart' show Payload;

String amount(int cents) =>
    '${cents < 0 ? '-' : ''}${cents.abs() ~/ 100},${(cents.abs() % 100).toString().padLeft(2, '0')} MZN';

const _channel = MethodChannel('nodi/push');
Future<void> unregisterPush(NodiApi api) async {
  try {
    final token = await _channel.invokeMethod<String>('current');
    if (token != null) await api('DELETE', 'devices', {'token': token});
  } on MissingPluginException {
    // This platform has no configured messaging service.
  }
}

class HistoryButton extends StatelessWidget {
  final NodiApi api;
  final bool driver;
  const HistoryButton({super.key, required this.api, required this.driver});
  @override
  Widget build(BuildContext context) => IconButton(
      tooltip: driver ? 'Histórico e ganhos' : 'Histórico e pagamentos',
      icon: const Icon(Icons.receipt_long_outlined),
      onPressed: () => Navigator.push(
          context,
          MaterialPageRoute(
              builder: (_) => HistoryScreen(api: api, driver: driver))));
}

class HistoryScreen extends StatefulWidget {
  const HistoryScreen({super.key, required this.api, required this.driver});
  final NodiApi api;
  final bool driver;
  @override
  State<HistoryScreen> createState() => _HistoryState();
}

class _HistoryState extends State<HistoryScreen> {
  Payload wallet = {};
  List items = [];
  bool sandbox = false, busy = false, mobileMoney = false;
  int offset = 0;
  String? notice;

  @override
  void initState() {
    super.initState();
    load();
  }

  Future<void> load({int? page, Future<String> Function()? action}) async {
    if (busy) return;
    setState(() {
      busy = true;
      notice = null;
    });
    try {
      if (action != null) notice = await action();
      final next = page ?? offset;
      final data = await widget.api(
          'GET', 'history?driver=${widget.driver}&offset=$next');
      if (widget.driver) wallet = await widget.api('GET', 'drivers/me/wallet');
      offset = next;
      items = data['items'];
      sandbox = data['simulation'];
      mobileMoney = data['mobileMoney'] == true;
    } catch (e) {
      notice = e is StateError
          ? e.message
          : 'Não foi possível confirmar. Actualiza o histórico.';
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<String> enable() async {
    try {
      final token = await _channel.invokeMethod<String>('enable');
      if (token == null)
        return 'Verifica a permissão de notificações e a configuração Firebase.';
      final result = await widget.api('PUT', 'devices', {'token': token});
      return result['enabled']
          ? 'Notificações activadas.'
          : 'Firebase indisponível no servidor.';
    } on MissingPluginException {
      return 'Notificações disponíveis no Android com Firebase configurado.';
    }
  }

  Future<void> submit(
      Payload row, String op, String title, Payload body) async {
    final ok = await showDialog<bool>(
        context: context,
        builder: (context) => AlertDialog(title: Text(title), actions: [
              TextButton(
                  onPressed: () => Navigator.pop(context, false),
                  child: const Text('Voltar')),
              FilledButton(
                  onPressed: () => Navigator.pop(context, true),
                  child: const Text('Confirmar'))
            ]));
    if (ok != true || !mounted) return;
    await load(action: () async {
      await widget.api('POST', "history/${row['id']}/$op", body);
      return op == 'rating' ? 'Avaliação registada.' : 'Pagamento actualizado.';
    });
  }

  Widget summary(String title, Payload row) => Card(
      child: Padding(
          padding: const EdgeInsets.all(16),
          child:
              Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(title, style: Theme.of(context).textTheme.titleMedium),
            Text("Bruto  ${amount(row['gross'])}"),
            Text("Comissão  ${amount(row['commission'])}"),
            Text("Ganho líquido  ${amount(row['net'])}"),
            Text(
                "${row['sandbox'] ? 'Saldo de teste' : (row['balance'] < 0 ? 'Comissão a entregar' : 'Saldo a receber')}  ${amount((row['balance'] as int).abs())}",
                style: Theme.of(context).textTheme.titleLarge)
          ])));

  Future<void> report(Payload row) async {
    var reason = '';
    final ok = await showDialog<bool>(
        context: context,
        builder: (context) => AlertDialog(
                title: const Text('Denunciar viagem'),
                content: TextField(
                    maxLines: 4,
                    maxLength: 800,
                    decoration:
                        const InputDecoration(hintText: 'Descreve o incidente'),
                    onChanged: (s) => reason = s.trim()),
                actions: [
                  TextButton(
                      onPressed: () => Navigator.pop(context, false),
                      child: const Text('Voltar')),
                  FilledButton(
                      onPressed: () {
                        if (reason.isNotEmpty) Navigator.pop(context, true);
                      },
                      child: const Text('Enviar denúncia'))
                ]));
    if (ok == true && mounted)
      await load(action: () async {
        await widget
            .api('POST', "history/${row['id']}/report", {'message': reason});
        return 'Denúncia registada.';
      });
  }

  Widget receipt(Payload row) {
    final completed = row['status'] == 'COMPLETED';
    final date = DateTime.parse(row['date']).toLocal();
    final gross = amount(row['gross']);
    final method = row['method'];
    final labels = {
      'CASH': 'Dinheiro',
      'MPESA': sandbox ? 'M-Pesa (teste)' : 'M-Pesa',
      'EMOLA': sandbox ? 'e-Mola (teste)' : 'e-Mola'
    };
    return Card(
        child: Padding(
            padding: const EdgeInsets.all(16),
            child:
                Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(
                  "${completed ? 'Concluída' : 'Cancelada'} · ${MaterialLocalizations.of(context).formatShortDate(date)} · ${TimeOfDay.fromDateTime(date).format(context)}"),
              Text(gross, style: Theme.of(context).textTheme.headlineSmall),
              if (row['gross'] > 0) ...[
                Text(
                    "${labels[method] ?? 'Método por escolher'} · ${row['paid'] ? 'Liquidado' : 'Pendente'}"),
                if (method == null && !widget.driver)
                  Wrap(spacing: 6, children: [
                    for (final entry in labels.entries)
                      if (entry.key == 'CASH' || sandbox || mobileMoney)
                        OutlinedButton(
                            onPressed: () => submit(
                                row,
                                'payment',
                                'Escolher ${entry.value} para $gross? A escolha é definitiva.',
                                {'method': entry.key}),
                            child: Text(entry.value))
                  ]),
                if (mobileMoney &&
                    !widget.driver &&
                    !row['paid'] &&
                    row['sandbox'] == false &&
                    (method == 'MPESA' || method == 'EMOLA'))
                  FilledButton(
                    onPressed: busy
                        ? null
                        : () => load(action: () async {
                              final result = await widget.api(
                                  'POST', "history/${row['id']}/checkout", {});
                              final uri = Uri.parse(result['url']);
                              if (uri.scheme != 'https' ||
                                  uri.host != 'paysuite.tech' ||
                                  uri.userInfo.isNotEmpty ||
                                  uri.port != 443 ||
                                  !await launchUrl(uri,
                                      mode: LaunchMode.externalApplication)) {
                                throw StateError(
                                    'Não foi possível abrir a PaySuite.');
                              }
                              return 'Confirma na PaySuite e actualiza o histórico dentro de um minuto.';
                            }),
                    child: Text('Pagar $gross com ${labels[method]}'),
                  ),
                if (!row['paid'] && method == 'CASH' && widget.driver)
                  FilledButton(
                      onPressed: () => submit(
                          row, 'cash', 'Recebeste $gross em dinheiro?', {}),
                      child: const Text('Confirmar recebimento')),
                if (!row['paid'] &&
                    row['sandbox'] == true &&
                    !widget.driver &&
                    sandbox)
                  FilledButton(
                      onPressed: () => submit(row, 'simulate',
                              'Simular $gross sem cobrança real?', {
                            'reference': row['reference'],
                            'gross': row['gross'],
                            'method': method
                          }),
                      child: const Text('Simular confirmação')),
              ],
              if (row['reported'] == true)
                const Text('Denúncia registada')
              else
                TextButton(
                    onPressed: () => report(row),
                    child: const Text('Denunciar viagem')),
              if (completed && row['stars'] == null) ...[
                Text(
                    widget.driver ? 'Avaliar passageiro' : 'Avaliar motorista'),
                Wrap(children: [
                  for (int i = 1; i <= 5; i++)
                    IconButton(
                        tooltip: '$i de 5',
                        icon: const Icon(Icons.star_outline),
                        onPressed: () => submit(row, 'rating',
                            'Atribuir $i de 5 estrelas?', {'stars': i}))
                ])
              ] else if (completed)
                Text("Avaliação enviada · ${row['stars']}/5")
            ])));
  }

  @override
  Widget build(BuildContext context) => Scaffold(
      appBar: AppBar(
          title: Text(
              widget.driver ? 'Histórico e ganhos' : 'Histórico e pagamentos'),
          actions: [
            IconButton(
                tooltip: 'Activar notificações',
                onPressed: busy ? null : () => load(action: enable),
                icon: const Icon(Icons.notifications_outlined)),
            IconButton(
                tooltip: 'Actualizar',
                onPressed: busy ? null : () => load(),
                icon: const Icon(Icons.refresh))
          ]),
      body: SafeArea(
          child: Column(children: [
        if (busy) const LinearProgressIndicator(),
        if (notice != null)
          Padding(padding: const EdgeInsets.all(12), child: Text(notice!)),
        Expanded(
            child: AbsorbPointer(
                absorbing: busy,
                child: ListView(padding: const EdgeInsets.all(12), children: [
                  if (widget.driver && wallet.isEmpty)
                    const Text('Sem ganhos registados.'),
                  if (wallet['cash'] != null)
                    summary('Ganhos reais', wallet['cash']),
                  if (wallet['simulation'] != null)
                    summary('Simulação · sem valor real', wallet['simulation']),
                  if (!busy && items.isEmpty)
                    const Text('Sem viagens nesta página.'),
                  for (final row in items) receipt(row),
                  Wrap(alignment: WrapAlignment.spaceBetween, children: [
                    if (offset > 0)
                      TextButton(
                          onPressed: () => load(page: offset - 20),
                          child: const Text('Anterior')),
                    if (items.length == 20)
                      TextButton(
                          onPressed: () => load(page: offset + 20),
                          child: const Text('Seguinte'))
                  ])
                ])))
      ])));
}
