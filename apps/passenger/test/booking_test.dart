import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nodi_passenger/booking.dart';

void main() {
  testWidgets('Recupera o pedido após perder a resposta sem repetir a reserva',
      (tester) async {
    final calls = <String>[];
    await tester.pumpWidget(MaterialApp(
        home: Booking(
            quote: 'q',
            api: (method, path, [body]) async {
              calls.add(path);
              if (method == 'POST') {
                expect(body, {'quoteId': 'q', 'requestKey': 'q'});
                throw StateError('Sem rede');
              }
              final trip = {
                'id': 't',
                'category': 'STANDARD',
                'totalCents': 33938,
                'status': 'SEARCHING'
              };
              if (path == 'trips/current') return {'trip': trip};
              return {
                ...trip,
                'status': 'ACCEPTED',
                'driverName': 'Ana',
                'etaSeconds': 107
              };
            })));
    await tester.pump();
    expect(find.text('A procurar motorista'), findsOneWidget);
    await tester.pump(const Duration(seconds: 2));
    await tester.pumpAndSettle();
    expect(find.text('Viagem aceite'), findsOneWidget);
    expect(find.text('Ana'), findsOneWidget);
    expect(calls, ['trips', 'trips/current', 'trips/t']);
  });
}
