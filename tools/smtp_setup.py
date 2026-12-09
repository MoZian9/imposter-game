#!/usr/bin/env python3
"""Point the project's auth mail at Gmail and switch the flows to codes.

  python3 tools/smtp_setup.py --password-file /home/sandbox/.vault/<entry>/password
  python3 tools/smtp_setup.py --check                 # read the current config only

What it sets, all through the Supabase management API:
  smtp_host smtp.gmail.com, smtp_port 465, smtp_user/from mozian29@gmail.com
  mailer_otp_length 6        (was 8, so a "six digit code" arrived as eight)
  rate_limit_email_sent 30   (was 2 an hour, which makes the flow useless)
  the signup and recovery templates, so both carry {{ .Token }} instead of a link

It does not touch mailer_autoconfirm. That flips to false only after a real mail
has been received and its code used.
"""
import argparse
import json
import sys
import urllib.request

REF = "zqixfmdohlllpxvxknjm"
TOKEN_FILE = "/home/sandbox/.vault/supabase-access-token-mozian9-182a80/password"
SENDER = "mozian29@gmail.com"

CONFIRM_SUBJECT = "كود تأكيد حسابك في إمبوستر"
CONFIRM_BODY = """<div dir="rtl" style="font-family:Tahoma,Arial,sans-serif;font-size:16px">
<h2>أهلاً بيك في إمبوستر</h2>
<p>كود تأكيد الحساب بتاعك:</p>
<p style="font-size:30px;font-weight:bold;letter-spacing:8px">{{ .Token }}</p>
<p>الكود صالح لمدة ساعة. لو مش انت اللي طلبت ده، اتجاهل الرسالة.</p>
</div>"""

RECOVERY_SUBJECT = "كود تغيير الباسورد في إمبوستر"
RECOVERY_BODY = """<div dir="rtl" style="font-family:Tahoma,Arial,sans-serif;font-size:16px">
<h2>تغيير الباسورد</h2>
<p>كود تغيير الباسورد بتاعك:</p>
<p style="font-size:30px;font-weight:bold;letter-spacing:8px">{{ .Token }}</p>
<p>الكود صالح لمدة ساعة. لو مش انت اللي طلبته، اتجاهل الرسالة والباسورد مش هيتغير.</p>
</div>"""


def token():
    with open(TOKEN_FILE) as f:
        return f.read().strip()


def call(method, path, body=None):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(f"https://api.supabase.com/v1/projects/{REF}{path}", data=data, method=method,
                                 headers={"Authorization": f"Bearer {token()}", "Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=120) as r:
        return json.loads(r.read())


def show(cfg):
    keys = ["smtp_host", "smtp_port", "smtp_user", "smtp_admin_email", "smtp_sender_name",
            "mailer_otp_length", "rate_limit_email_sent", "smtp_max_frequency", "mailer_autoconfirm"]
    for k in keys:
        v = cfg.get(k)
        if k == "smtp_pass":
            v = "set" if v else "empty"
        print(f"  {k} = {v}")
    for t in ("mailer_templates_confirmation_content", "mailer_templates_recovery_content"):
        body = cfg.get(t) or ""
        print(f"  {t}: {len(body)} chars, {'carries .Token' if '.Token' in body else 'NO .Token (still a link)'}")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--password-file")
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--no-templates", action="store_true")
    a = ap.parse_args()

    cfg = call("GET", "/config/auth")
    if a.check:
        print("current config:")
        show(cfg)
        return
    if not a.password_file:
        sys.exit("need --password-file (the vault copy) or --check")

    with open(a.password_file) as f:
        password = f.read().strip().replace(" ", "")
    if len(password) < 12:
        sys.exit(f"that does not look like a Google app password ({len(password)} chars after removing spaces)")

    patch = {
        "smtp_host": "smtp.gmail.com",
        "smtp_port": "465",
        "smtp_user": SENDER,
        "smtp_pass": password,
        "smtp_admin_email": SENDER,
        "smtp_sender_name": "Imposter",
        "mailer_otp_length": 6,
        "rate_limit_email_sent": 30,
    }
    if not a.no_templates:
        patch["mailer_subjects_confirmation"] = CONFIRM_SUBJECT
        patch["mailer_templates_confirmation_content"] = CONFIRM_BODY
        patch["mailer_subjects_recovery"] = RECOVERY_SUBJECT
        patch["mailer_templates_recovery_content"] = RECOVERY_BODY

    call("PATCH", "/config/auth", patch)
    print("applied. config now reads:")
    cfg = call("GET", "/config/auth")
    print(f"  smtp_pass = {'set' if cfg.get('smtp_pass') else 'EMPTY'}")
    show(cfg)


if __name__ == "__main__":
    main()
