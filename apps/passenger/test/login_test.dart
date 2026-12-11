import 'package:flutter_test/flutter_test.dart';
import 'package:nodi_passenger/main.dart' as app;

void main() {
  testWidgets('O registo começa com o telefone', (tester) async {
    app.main();
    await tester.pumpAndSettle();
    expect(find.text('NODI · Passageiro'), findsOneWidget);
    expect(find.text('Número de telefone'), findsOneWidget);
    expect(find.text('Pedir código'), findsOneWidget);
  });
}
