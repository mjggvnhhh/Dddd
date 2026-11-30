import random
import time

from java import dynamic_proxy

from android.content import BroadcastReceiver, Intent, IntentFilter

from android_utils import log, run_on_ui_thread

ACTION_APP_EVENT = "com.clawd.pet.BRIDGE_APP_EVENT"
ACTION_TG_EVENT = "com.clawd.pet.BRIDGE_TG_EVENT"

APP_PACKAGE = "com.clawd.pet"


class _AppEventReceiver(dynamic_proxy(BroadcastReceiver)):
    def __init__(self, bridge):
        super().__init__()
        self._bridge = bridge

    def onReceive(self, context, intent):
        try:
            if intent is None or intent.getAction() != ACTION_APP_EVENT:
                return
            event = str(intent.getStringExtra("event") or "")
            if event:
                self._bridge._on_app_event(event)
        except Exception as e:
            log("[clawd_bridge] receive error: {}".format(e))


class ClawdBridge(object):
    """Мост между плагином Clawd в Telegram и приложением Clawd (com.clawd.pet).

    Плагин -> приложение: события Telegram (новое сообщение, твой ответ, чат).
    Приложение -> плагин: события оверлей-питомца (тап, прыжок, поглаживание,
    бросок, висение, тряска, танец, какашка) — плагинный Clawd повторяет реакцию.
    """

    def __init__(self, plugin):
        self._plugin = plugin
        self._receiver = None
        self._last_events = {}

    def start(self):
        if self._receiver is not None:
            return
        self._receiver = _AppEventReceiver(self)

        def _register():
            try:
                context = self._plugin._current_activity()
                if context is None:
                    return
                context.registerReceiver(self._receiver, IntentFilter(ACTION_APP_EVENT))
            except Exception as e:
                log("[clawd_bridge] register error: {}".format(e))

        run_on_ui_thread(_register)

    def stop(self):
        receiver = self._receiver
        self._receiver = None
        if receiver is None:
            return

        def _unregister():
            try:
                context = self._plugin._current_activity()
                if context is not None:
                    context.unregisterReceiver(receiver)
            except Exception as e:
                log("[clawd_bridge] unregister error: {}".format(e))

        run_on_ui_thread(_unregister)

    def send_tg_event(self, event, name=None, length=0):
        def _send():
            try:
                context = self._plugin._current_activity()
                if context is None:
                    return
                intent = Intent(ACTION_TG_EVENT)
                intent.putExtra("event", str(event))
                intent.putExtra("length", int(length or 0))
                if name:
                    intent.putExtra("name", str(name))
                context.sendBroadcast(intent)
            except Exception as e:
                log("[clawd_bridge] send error: {}".format(e))

        run_on_ui_thread(_send)

    def _on_app_event(self, event):
        now = time.monotonic()
        if now - self._last_events.get(event, 0.0) < 0.8:
            return
        self._last_events[event] = now
        self._react(event, now)

    def _react(self, event, now):
        plugin = self._plugin

        def _run():
            try:
                if plugin._unloaded or not plugin._running or plugin._pet is None:
                    return
                t = time.monotonic()
                if event == "tap":
                    plugin._set_expr("surprised", 0.6)
                    plugin._hop(plugin._dp(330))
                elif event == "jump":
                    plugin._set_expr("happy", 1.2)
                    plugin._hop(plugin._dp(720))
                    plugin._spawn_particle("spark")
                elif event == "pet":
                    plugin._set_expr("happy", 1.5)
                    plugin._spawn_particle("heart")
                    if random.random() < 0.5:
                        plugin._say("pet")
                elif event == "throw":
                    plugin._set_expr("surprised", 1.0)
                    plugin._say("throw")
                elif event == "hang":
                    plugin._set_expr("surprised", 0.8)
                    plugin._say("hang")
                elif event == "shake":
                    plugin._apply_shake(t, bool(plugin._cfg.get("gravity", False)))
                elif event == "dance":
                    plugin._set_expr("happy", 2.0)
                    plugin._wave_until = t + 1.8
                    if random.random() < 0.6:
                        plugin._say("music")
                elif event == "poop":
                    plugin._set_expr("happy", 1.5)
                    if random.random() < 0.6:
                        plugin._say("poop")
            except Exception as e:
                log("[clawd_bridge] react error: {}".format(e))

        run_on_ui_thread(_run)
