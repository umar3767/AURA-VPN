import 'package:hiddify/features/connection/model/connection_failure.dart';
import 'package:hiddify/features/connection/model/connection_status.dart';

const socialPackages = {
  'com.zhiliaoapp.musically': 'TikTok',
  'com.ss.android.ugc.trill': 'TikTok · Asia',
  'com.zhiliaoapp.musically.go': 'TikTok Lite',
  'com.ss.android.ugc.tiktok.lite': 'TikTok Lite · Asia',
};

bool trustedCatalogLink(String link) {
  final uri = Uri.tryParse(link);
  return uri != null &&
      uri.scheme == 'https' &&
      uri.host == 'raw.githubusercontent.com' &&
      uri.userInfo.isEmpty &&
      !uri.hasPort &&
      uri.path.startsWith('/hiddify/hiddify-app/') &&
      !uri.hasQuery &&
      !uri.hasFragment;
}

// Only retry a previously live session after an unexpected core failure.
// The core owns transient Waiting and network changes. Never retry a clean stop or denied consent.
class Recovery {
  String? _id;
  int _attempts = 0;
  int generation = 0;
  DateTime? _since;

  void stop() {
    generation++;
    _id = null;
    _since = null;
    _attempts = 0;
  }

  Duration? transition(ConnectionStatus status, String? id, DateTime now) {
    generation++;
    if (_id != id) stop();
    if (status is Connected) {
      _id = id;
      _since ??= now;
    }
    if (status is Disconnecting) stop();
    if (status is! Disconnected) return null;
    final failure = status.connectionFailure;
    if (_id == null ||
        (failure is! UnexpectedConnectionFailure &&
            failure is! BackgroundCoreNotAvailable)) {
      stop();
      return null;
    }
    if (_since != null && now.difference(_since!).inMinutes >= 1) _attempts = 0;
    _since = null;
    if (_attempts >= 3) return null;
    return Duration(seconds: 2 << _attempts++);
  }
}
