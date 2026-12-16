import 'package:flutter_test/flutter_test.dart';
import 'package:hiddify/features/connection/model/connection_failure.dart';
import 'package:hiddify/features/connection/model/connection_status.dart';
import 'package:hiddify/features/home/widget/policy.dart';

void main() {
  final now = DateTime.utc(2026);
  const lost = Disconnected(UnexpectedConnectionFailure());
  test('Aether discovery accepts only official HTTPS catalog paths', () {
    expect(
      trustedCatalogLink(
        'https://raw.githubusercontent.com/hiddify/hiddify-app/main/profile',
      ),
      isTrue,
    );
    for (final url in [
      'http://raw.githubusercontent.com/hiddify/hiddify-app/main/profile',
      'https://raw.githubusercontent.com/other/test',
      'https://raw.githubusercontent.com@invalid.test/hiddify/hiddify-app/a',
    ]) {
      expect(trustedCatalogLink(url), isFalse);
    }
  });
  test('no start on denied consent, manual stops or a changed profile', () {
    for (final event in [
      const Disconnected(),
      const Disconnected(MissingVpnPermission()),
      const Disconnecting(),
    ]) {
      final r = Recovery()..transition(const Connected(), 'a', now);
      expect(r.transition(event, 'a', now), isNull);
      expect(r.transition(lost, 'a', now), isNull);
    }
    final r = Recovery()..transition(const Connected(), 'a', now);
    expect(r.transition(lost, 'b', now), isNull);
  });
  test('only a real prior connection enables bounded recovery', () {
    final r = Recovery();
    expect(r.transition(lost, 'a', now), isNull);
    expect(r.transition(const Connected(), 'a', now), isNull);
    expect(r.transition(const Waiting(), 'a', now), isNull);
    for (final delay in [2, 4, 8]) {
      expect(r.transition(lost, 'a', now), Duration(seconds: delay));
    }
    expect(r.transition(lost, 'a', now), isNull);
  });
}
