import 'package:flutter/material.dart';
import 'places.dart';

String meticais(int cents) =>
    '${cents ~/ 100},${(cents % 100).toString().padLeft(2, '0')} MZN';
String distance(int meters) => meters < 1000
    ? '$meters m'
    : '${(meters / 1000).toStringAsFixed(1).replaceAll('.', ',')} km';

String instruction(Json step) {
  final street = step['street'] as String;
  final action = switch (step['maneuver']) {
    'depart' => 'Inicia o percurso',
    'arrive' => 'Chegada ao destino',
    'roundabout' || 'rotary' => 'Entra na rotunda',
    'exit roundabout' || 'exit rotary' => 'Sai da rotunda',
    _ => switch (step['modifier']) {
        'left' || 'sharp left' => 'Vira à esquerda',
        'right' || 'sharp right' => 'Vira à direita',
        'slight left' => 'Segue ligeiramente à esquerda',
        'slight right' => 'Segue ligeiramente à direita',
        'uturn' => 'Inverte a marcha',
        _ => 'Segue em frente',
      }
  };
  return street.isEmpty ? action : '$action · $street';
}

class EstimatePanel extends StatelessWidget {
  final Json result;
  final String? selected;
  final ValueChanged<String> onSelect;
  const EstimatePanel(
      {super.key,
      required this.result,
      required this.selected,
      required this.onSelect});

  @override
  Widget build(BuildContext context) {
    final route = result['route'] as Json;
    final steps = route['steps'] as List;
    final minutes = (route['seconds'] / 60).ceil();
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      Wrap(
          alignment: WrapAlignment.spaceBetween,
          crossAxisAlignment: WrapCrossAlignment.center,
          children: [
            Text('${distance(route['meters'])}  ·  $minutes min',
                style: Theme.of(context).textTheme.titleMedium),
            if (steps.isNotEmpty)
              TextButton(
                  onPressed: () => showModalBottomSheet<void>(
                      context: context,
                      showDragHandle: true,
                      useSafeArea: true,
                      builder: (context) => ListView.builder(
                          itemCount: steps.length,
                          itemBuilder: (_, i) => ListTile(
                              leading: Text('${i + 1}'),
                              title: Text(instruction(steps[i])),
                              subtitle: Text(distance(steps[i]['meters']))))),
                  child: const Text('Ver percurso')),
          ]),
      const Text('Estimativas de teste · sem trânsito em tempo real'),
      for (final q in result['quotes'])
        Card(
            margin: const EdgeInsets.only(top: 6),
            color: selected == q['id']
                ? Theme.of(context).colorScheme.primaryContainer
                : null,
            child: ListTile(
              selected: selected == q['id'],
              onTap: () => onSelect(q['id']),
              leading: Icon(q['category'] == 'MOTO'
                  ? Icons.two_wheeler
                  : q['category'] == 'COMFORT'
                      ? Icons.airline_seat_recline_extra
                      : Icons.directions_car_outlined),
              title: Text(q['name']),
              subtitle: Text(meticais(q['totalCents'])),
              trailing: Icon(selected == q['id']
                  ? Icons.check_circle
                  : Icons.radio_button_unchecked),
            )),
    ]);
  }
}
