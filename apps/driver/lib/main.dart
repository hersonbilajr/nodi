import 'package:flutter/material.dart';
import 'package:nodi_shared/nodi_shared.dart';
import 'dispatch.dart';

void main() => runApp(NodiApp(
    title: 'NODI · Motorista',
    driver: true,
    planner: (api, live) => DispatchScreen(api: api, live: live)));
