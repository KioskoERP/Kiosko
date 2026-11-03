"""Reference model for Prompt 0.7. No network calls or WhatsApp auto-send."""
from __future__ import annotations

import re
import unicodedata
from datetime import datetime, time, timedelta
from urllib.parse import quote, unquote
from zoneinfo import ZoneInfo

ALLOWED_APPS = {
    "kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"
}
ALLOWED_VARIABLES = {"name", "amount", "date", "app", "summary"}
SECRET_TERMS = re.compile(
    r"\b(pin|otp|passcode|password|mot de passe|code secret|secret code|one time password|one time code|verification code|security code|code de verification|code de validation|code de connexion|code d acces|access token|refresh token|token)\b",
    re.I,
)
LABELLED_CODE = re.compile(
    r"\b(pin|otp|code|verification code|security code|code de verification|code de validation|code de connexion)\s*[:#= -]?\s*\d{4,8}\b",
    re.I,
)
TRAILING_CODE = re.compile(r"\b\d{4,8}\s*(pin|otp)\b", re.I)
BARE_CODE = re.compile(r"\b(?!19\d{2}\b|20\d{2}\b)\d{4,8}\b")
INTERNATIONAL_PHONE = re.compile(r"(?<!\d)\+\s?\d(?:[\s().-]?\d){6,14}(?!\d)")
CAMEROON_PHONE = re.compile(r"(?<!\d)(?:237[\s().-]?)?6(?:[\s().-]?\d){8}(?!\d)")
PLACEHOLDER = re.compile(r"\{\{([a-z_]+)}}")

APP_SECTIONS = {
    "kiosko": ("metrics", "alerts", "tasks", "deadlines"),
    "bootik": ("metrics", "alerts", "tasks", "deadlines"),
    "zipple": ("metrics", "alerts", "tasks", "deadlines"),
    "naxa_services": ("metrics", "alerts", "tasks", "deadlines"),
    "cotiz": ("metrics", "alerts", "tasks", "deadlines"),
    "loyable": ("metrics", "alerts", "tasks", "deadlines"),
    "naxa_hotel": ("metrics", "alerts", "tasks", "deadlines"),
}


def normalize(value: str) -> str:
    text = unicodedata.normalize("NFKD", value)
    text = "".join(c for c in text if not unicodedata.combining(c))
    return text.lower().replace("’", "'")


def is_safe_message(message: str) -> bool:
    if not message or not message.strip() or len(message) > 4096:
        return False
    text = normalize(message)
    return not any(rx.search(text) for rx in (SECRET_TERMS, LABELLED_CODE, TRAILING_CODE, BARE_CODE, INTERNATIONAL_PHONE, CAMEROON_PHONE))


def require_safe_message(message: str) -> None:
    if not is_safe_message(message):
        raise ValueError("Credential or ambiguous numeric code in message")


def render_template(template: str, values: dict[str, str]) -> str:
    if not template or len(template) > 4096:
        raise ValueError("Invalid template length")
    keys = set(PLACEHOLDER.findall(template))
    if not keys <= ALLOWED_VARIABLES:
        raise ValueError("Unknown template variable")
    for key in keys:
        if key not in values:
            raise ValueError(f"Missing variable {key}")
    result = PLACEHOLDER.sub(lambda m: values[m.group(1)].strip(), template)
    if "{{" in result or "}}" in result:
        raise ValueError("Malformed or unresolved placeholder")
    require_safe_message(result)
    return result


def build_wa_me_link(message: str) -> str:
    require_safe_message(message)
    return "https://wa.me/?text=" + quote(message, safe="-._~")


def format_xaf(amount: int) -> str:
    if amount < 0:
        raise ValueError("Negative XAF amount")
    raw = str(amount)
    groups = []
    while raw:
        groups.append(raw[-3:])
        raw = raw[:-3]
    return " ".join(reversed(groups)) + " F"


def next_local_run(now: datetime, hhmm: str) -> datetime:
    if not re.fullmatch(r"(?:[01]\d|2[0-3]):[0-5]\d", hhmm):
        raise ValueError("Time must use HH:mm")
    h, m = map(int, hhmm.split(":"))
    local = now.replace(hour=h, minute=m, second=0, microsecond=0)
    return local if local > now else local + timedelta(days=1)


def compose_briefing(app_name: str, kind: str, date_label: str,
                     sections: list[tuple[str, list[str]]], no_activity: str) -> str:
    if kind not in {"morning", "evening"} or not app_name.strip():
        raise ValueError("Invalid briefing context")
    if len({key for key, _ in sections}) != len(sections):
        raise ValueError("Duplicate section")
    title = "Briefing du matin" if kind == "morning" else "Briefing du soir"
    lines = [f"{title} — {app_name}", f"Date : {date_label}"]
    for title, items in sections:
        lines += ["", f"{title} :"]
        if not items:
            lines += [f"• {no_activity}"]
        else:
            for item in items:
                if not item.strip() or len(item) > 240:
                    raise ValueError("Invalid briefing item")
                lines += [f"• {item.strip()}"]
    message = "\n".join(lines)
    require_safe_message(message)
    return message


def timezone_for_name(name: str) -> ZoneInfo:
    return ZoneInfo(name)
