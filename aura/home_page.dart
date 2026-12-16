import 'package:flutter/material.dart';
import 'package:flutter_hooks/flutter_hooks.dart';
import 'package:hiddify/core/localization/translations.dart';
import 'package:hiddify/core/preferences/general_preferences.dart';
import 'package:hiddify/core/router/bottom_sheets/bottom_sheets_notifier.dart';
import 'package:hiddify/core/router/dialog/dialog_notifier.dart';
import 'package:hiddify/features/connection/model/connection_status.dart';
import 'package:hiddify/features/connection/notifier/connection_notifier.dart';
import 'package:hiddify/features/home/widget/policy.dart';
import 'package:hiddify/features/profile/model/profile_entity.dart';
import 'package:hiddify/features/profile/notifier/active_profile_notifier.dart';
import 'package:hiddify/features/profile/notifier/profile_notifier.dart';
import 'package:hiddify/features/proxy/active/active_proxy_card.dart';
import 'package:hiddify/features/proxy/active/active_proxy_delay_indicator.dart';
import 'package:hiddify/features/proxy/active/active_proxy_notifier.dart';
import 'package:hiddify/features/settings/data/config_option_repository.dart';
import 'package:hiddify/singbox/model/singbox_config_enum.dart';
import 'package:hooks_riverpod/hooks_riverpod.dart';
import 'package:installed_apps/installed_apps.dart';

const _ice = Color(0xff93bbff);
const _mint = Color(0xff78f5d6);
const _muted = Color(0xffb2bed4);
const _ink = Color(0xff090e19);

class HomePage extends HookConsumerWidget {
  const HomePage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final t = ref.watch(translationsProvider).requireValue;
    final state = ref.watch(connectionNotifierProvider);
    final status = state.valueOrNull;
    final active = ref.watch(activeProfileProvider);
    final profile = active.valueOrNull;
    final health = ref.watch(connectionHealthProvider);
    final target = ref.watch(Preferences.auraPackage);
    final pending = useState(false);
    final busy =
        pending.value || ref.watch(addProfileNotifierProvider).isLoading;
    final off = status is Disconnected || state.hasError;
    final online = status is Connected;
    final switching =
        status is Connecting || status is Waiting || status is HotReloading;
    final failure = status is Disconnected ? status.connectionFailure : null;
    final accent = online ? _mint : _ice;
    final sheets = ref.read(bottomSheetsNotifierProvider.notifier);
    final dialogs = ref.read(dialogNotifierProvider.notifier);
    final label = state.hasError || failure != null
        ? 'Ошибка подключения'
        : online && (health?.degraded ?? false)
        ? 'Канал нестабилен'
        : online && (health?.hopPending ?? false)
        ? 'Ожидание маршрута'
        : status?.present(t) ?? 'Запуск…';
    final canChange = off && !busy;

    void notice(String text) {
      if (context.mounted) {
        ScaffoldMessenger.of(
          context,
        ).showSnackBar(SnackBar(content: Text(text)));
      }
    }

    Future<void> aether() async {
      if (busy) return;
      pending.value = true;
      try {
        ref.invalidate(freeProfilesNotifierProvider);
        final catalog = await ref.read(
          freeProfilesFilteredByRegionProvider.future,
        );
        if (!context.mounted) return;
        final item = catalog
            .where(
              (p) =>
                  p.title.en == 'Aether' &&
                  trustedCatalogLink(p.sublink) &&
                  p.consent.en.trim().isNotEmpty &&
                  (p.neededFeatures?.isEmpty ?? true),
            )
            .firstOrNull;
        if (item == null) {
          notice(
            'Aether недоступен для этого региона. Можно добавить свой профиль через +.',
          );
          return;
        }
        if (!await dialogs.showFreeProfileConsent(
          title: item.title.en,
          consent: item.consent.en,
        )) {
          return;
        }
        if (!context.mounted) return;
        await ref
            .read(addProfileNotifierProvider.notifier)
            .addManual(
              url: item.sublink,
              userOverride: UserOverride(
                name: item.title.en,
                updateInterval: 12,
              ),
            );
      } catch (_) {
        notice(
          'Не удалось открыть каталог Hiddify. Попробуйте позже или добавьте свой профиль.',
        );
      } finally {
        if (context.mounted) pending.value = false;
      }
    }

    Future<void> toggle() async {
      if (off) {
        if (profile == null) return aether();
        if (target.isNotEmpty &&
            (!socialPackages.containsKey(target) ||
                await InstalledApps.isAppInstalled(target) != true)) {
          notice('Выбранное приложение не найдено. Измените маршрут.');
          return;
        }
        if (!context.mounted ||
            !await dialogs.showExperimentalFeatureNotice()) {
          return;
        }
        if (!context.mounted) return;
        if (target.isNotEmpty) {
          await ref
              .read(ConfigOptions.serviceMode.notifier)
              .update(ServiceMode.tun);
        }
      }
      if (context.mounted) {
        await ref.read(connectionNotifierProvider.notifier).toggleConnection();
      }
    }

    Future<void> chooseRoute() async {
      final installed = <String>[];
      for (final id in socialPackages.keys) {
        if (await InstalledApps.isAppInstalled(id) == true) installed.add(id);
      }
      if (!context.mounted) return;
      final selected = await showModalBottomSheet<String>(
        context: context,
        useSafeArea: true,
        showDragHandle: true,
        builder: (ctx) => SafeArea(
          child: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                for (final id in ['', ...installed])
                  ListTile(
                    leading: Icon(
                      id.isEmpty ? Icons.phone_android : Icons.music_note,
                    ),
                    title: Text(
                      id.isEmpty
                          ? 'Обычные правила Hiddify'
                          : 'Только ${socialPackages[id]}',
                    ),
                    subtitle: id.isEmpty
                        ? const Text('По умолчанию — всё устройство')
                        : Text(id),
                    trailing: id == target ? const Icon(Icons.check) : null,
                    onTap: () => Navigator.pop(ctx, id),
                  ),
                if (installed.isEmpty)
                  const ListTile(
                    title: Text('TikTok не найден'),
                    subtitle: Text(
                      'Установите TikTok или TikTok Lite для отдельного маршрута.',
                    ),
                  ),
                const Padding(
                  padding: EdgeInsets.all(20),
                  child: Text(
                    'Режим TikTok заменяет список приложений в настройках Hiddify. Другие приложения идут напрямую.',
                  ),
                ),
              ],
            ),
          ),
        ),
      );
      if (selected == null ||
          !context.mounted ||
          ref.read(connectionNotifierProvider).valueOrNull is! Disconnected) {
        return;
      }
      if (selected.isNotEmpty) {
        await ref
            .read(ConfigOptions.serviceMode.notifier)
            .update(ServiceMode.tun);
      }
      if (context.mounted) {
        await ref.read(Preferences.auraPackage.notifier).update(selected);
      }
    }

    final action = !off
        ? 'Отключить'
        : busy
        ? 'Загрузка…'
        : profile == null
        ? 'Добавить Aether'
        : 'Подключить';
    return Scaffold(
      backgroundColor: _ink,
      body: DecoratedBox(
        decoration: BoxDecoration(
          gradient: RadialGradient(
            center: const Alignment(0, -.34),
            radius: .86,
            colors: [accent.withValues(alpha: .17), _ink],
          ),
        ),
        child: SafeArea(
          child: Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 520),
              child: ListView(
                padding: const EdgeInsets.fromLTRB(20, 14, 20, 22),
                children: [
                  Row(
                    children: [
                      const Icon(
                        Icons.change_history_rounded,
                        color: _mint,
                        size: 30,
                      ),
                      const SizedBox(width: 10),
                      const Text(
                        'AURA',
                        style: TextStyle(
                          color: Colors.white,
                          letterSpacing: 6,
                          fontWeight: FontWeight.w800,
                          fontSize: 20,
                        ),
                      ),
                      const Spacer(),
                      IconButton(
                        tooltip: 'Добавить профиль',
                        onPressed: canChange
                            ? () => sheets.showAddProfile()
                            : null,
                        icon: const Icon(Icons.add_circle_outline, color: _ice),
                      ),
                    ],
                  ),
                  const SizedBox(height: 22),
                  Semantics(
                    liveRegion: true,
                    child: Text(
                      label,
                      textAlign: TextAlign.center,
                      style: const TextStyle(
                        fontSize: 25,
                        color: Colors.white,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ),
                  const SizedBox(height: 8),
                  if (failure != null)
                    TextButton(
                      onPressed: () =>
                          dialogs.showCustomAlertFromErr(failure.present(t)),
                      child: const Text('Подробнее об ошибке'),
                    ),
                  const ActiveProxyDelayIndicator(),
                  const SizedBox(height: 20),
                  Center(
                    child: Container(
                      padding: const EdgeInsets.all(13),
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        border: Border.all(
                          color: accent.withValues(alpha: .36),
                        ),
                        boxShadow: [
                          BoxShadow(
                            color: accent.withValues(alpha: .13),
                            blurRadius: 46,
                          ),
                        ],
                      ),
                      child: SizedBox.square(
                        dimension: 164,
                        child: Stack(
                          fit: StackFit.expand,
                          children: [
                            Material(
                              shape: const CircleBorder(),
                              clipBehavior: Clip.antiAlias,
                              color: Colors.transparent,
                              child: Ink(
                                decoration: BoxDecoration(
                                  shape: BoxShape.circle,
                                  gradient: LinearGradient(
                                    begin: Alignment.topLeft,
                                    end: Alignment.bottomRight,
                                    colors: [
                                      accent,
                                      if (online)
                                        const Color(0xff42bbab)
                                      else
                                        const Color(0xff77ebdf),
                                    ],
                                  ),
                                ),
                                child: InkWell(
                                  customBorder: const CircleBorder(),
                                  onTap:
                                      busy ||
                                          active.isLoading ||
                                          status is Disconnecting ||
                                          status == null && !state.hasError
                                      ? null
                                      : toggle,
                                  child: Column(
                                    mainAxisAlignment: MainAxisAlignment.center,
                                    children: [
                                      Icon(
                                        profile == null
                                            ? Icons.add_rounded
                                            : Icons.power_settings_new_rounded,
                                        size: 46,
                                        color: _ink,
                                      ),
                                      const SizedBox(height: 10),
                                      Padding(
                                        padding: const EdgeInsets.symmetric(
                                          horizontal: 15,
                                        ),
                                        child: FittedBox(
                                          fit: BoxFit.scaleDown,
                                          child: Text(
                                            action,
                                            style: const TextStyle(
                                              fontSize: 15,
                                              color: _ink,
                                              fontWeight: FontWeight.bold,
                                            ),
                                          ),
                                        ),
                                      ),
                                    ],
                                  ),
                                ),
                              ),
                            ),
                            if (switching || busy)
                              const IgnorePointer(
                                child: CircularProgressIndicator(
                                  strokeWidth: 3,
                                  color: Colors.white,
                                ),
                              ),
                          ],
                        ),
                      ),
                    ),
                  ),
                  const SizedBox(height: 28),
                  Material(
                    color: const Color(0xff172134),
                    borderRadius: BorderRadius.circular(24),
                    clipBehavior: Clip.antiAlias,
                    child: Column(
                      children: [
                        _row(
                          Icons.layers_outlined,
                          'Профиль',
                          profile?.name ?? 'Добавить вручную',
                          busy
                              ? null
                              : () => profile == null
                                    ? sheets.showAddProfile()
                                    : sheets.showProfilesOverview(),
                        ),
                        const Divider(
                          height: 1,
                          indent: 58,
                          color: Color(0xff29354b),
                        ),
                        _row(
                          Icons.alt_route_rounded,
                          'Маршрут',
                          target.isEmpty
                              ? (ref.watch(Preferences.perAppProxyEnabled)
                                    ? 'По правилам приложений'
                                    : 'Всё устройство')
                              : 'Только ${socialPackages[target] ?? 'TikTok'}',
                          canChange ? chooseRoute : null,
                        ),
                      ],
                    ),
                  ),
                  if (profile != null && profile.name != 'Aether' && canChange)
                    TextButton(
                      onPressed: aether,
                      child: const Text(
                        'Найти Aether в Hiddify',
                        style: TextStyle(color: _ice),
                      ),
                    ),
                  if (profile == null)
                    const Padding(
                      padding: EdgeInsets.all(16),
                      child: Text(
                        'Aether из каталога Hiddify • WARP / MASQUE\nПеред импортом ознакомьтесь с условиями.',
                        textAlign: TextAlign.center,
                        style: TextStyle(color: _muted, fontSize: 13),
                      ),
                    ),
                  const SizedBox(height: 10),
                  const ActiveProxyFooter(),
                  const Text(
                    'На основе Hiddify 5.9.15',
                    textAlign: TextAlign.center,
                    style: TextStyle(color: _muted, fontSize: 12),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _row(IconData icon, String title, String value, VoidCallback? tap) =>
      ListTile(
        enabled: tap != null,
        onTap: tap,
        minVerticalPadding: 14,
        leading: Icon(icon, color: _mint),
        title: Text(title, style: const TextStyle(color: _muted, fontSize: 12)),
        subtitle: Text(
          value,
          maxLines: 2,
          overflow: TextOverflow.ellipsis,
          style: const TextStyle(
            color: Colors.white,
            fontSize: 16,
            fontWeight: FontWeight.w600,
          ),
        ),
        trailing: Icon(
          tap == null
              ? Icons.lock_outline_rounded
              : Icons.chevron_right_rounded,
          color: _muted,
        ),
      );
}
