import random
import time

from android.content import Intent
from android.net import Uri

from android_utils import log, run_on_ui_thread

ACTION_TG_EVENT = "com.clawd.pet.BRIDGE_TG_EVENT"

APP_PACKAGE = "com.clawd.pet"
BRIDGE_URI = "content://com.clawd.pet.bridge"


class ClawdBridge(object):
    """Мост между плагином Clawd в Telegram и приложением Clawd (com.clawd.pet).

    Плагин -> приложение: события Telegram (новое сообщение, твой ответ, чат)
    через broadcast BRIDGE_TG_EVENT (приложение принимает через TgBridge).

    Приложение -> плагин: события оверлей-питомца (тап, прыжок, поглаживание,
    бросок, висение, тряска, танец, какашка) плагин забирает опросом
    ContentProvider приложения (content://com.clawd.pet.bridge, method "poll").
    """

    def __init__(self, plugin):
        self._plugin = plugin
        self._next_poll = 0.0
        self._last_events = {}

    def start(self):
        pass

    def stop(self):
        self._next_poll = 0.0

    def poll(self, now):
        if now < self._next_poll:
            return
        self._next_poll = now + 0.4
        try:
            context = self._plugin._current_activity()
            if context is None:
                return
            resolver = context.getContentResolver()
            bundle = resolver.call(Uri.parse(BRIDGE_URI), "poll", None, None)
            if bundle is None:
                return
            events = bundle.getStringArray("events")
            for event in events or []:
                self._on_app_event(str(event))
        except Exception as e:
            log("[clawd_bridge] poll error: {}".format(e))

    def send_tg_event(self, event, name=None, length=0):
        def _send():
            try:
                context = self._plugin._current_activity()
                if context is None:
                    return
                intent = Intent(ACTION_TG_EVENT)
                intent.setPackage(APP_PACKAGE)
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
