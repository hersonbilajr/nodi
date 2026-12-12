import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nodi_passenger/estimate.dart';
import 'package:nodi_passenger/places.dart';

void main() {
  testWidgets('Mostra a tarifa em meticais e abre as instruções',
      (tester) async {
    String? selected;
    await tester.pumpWidget(MaterialApp(
        home: Scaffold(
            body: EstimatePanel(result: const {
      'route': {
        'meters': 14519,
        'seconds': 913,
        'steps': [
          {'maneuver': 'depart', 'street': 'Avenida', 'meters': 350}
        ]
      },
      'quotes': [
        {
          'id': '1',
          'name': 'Nodi Moto',
          'category': 'MOTO',
          'totalCents': 18802
        }
      ],
    }, selected: null, onSelect: (value) => selected = value))));
    expect(find.text('14,5 km  ·  16 min'), findsOneWidget);
    await tester.tap(find.text('188,02 MZN'));
    expect(selected, '1');
    await tester.tap(find.text('Ver percurso'));
    await tester.pumpAndSettle();
    expect(find.text('Inicia o percurso · Avenida'), findsOneWidget);
  });

  testWidgets('Pesquisa limitada preserva sugestões locais e respeita a pausa',
      (tester) async {
    final requests = <String>[];
    await tester.pumpWidget(MaterialApp(
        home: PlacePicker(
            api: (method, path, [data]) async {
              requests.add(path);
              if (path == 'me/favorites') return {'items': []};
              return {
                'limited': true,
                'items': [
                  {
                    'label': 'Alto Maé A',
                    'point': {'lat': -25.96, 'lon': 32.57}
                  }
                ]
              };
            },
            title: 'Destino',
            onMap: () {})));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField), 'Alt');
    await tester.pump(const Duration(milliseconds: 250));
    await tester.enterText(find.byType(TextField), 'Alto');
    await tester.pump(const Duration(milliseconds: 300));
    expect(requests, ['me/favorites']);
    await tester.pump(const Duration(milliseconds: 250));
    await tester.pump();
    expect(requests.last, 'places/autocomplete?q=Alto');
    expect(find.text('Alto Maé A'), findsOneWidget);
    expect(find.textContaining('Pesquisa limitada'), findsOneWidget);
  });
}
