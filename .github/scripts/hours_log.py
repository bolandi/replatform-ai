"""Turn "Time spent: N hours" issue comments into a Markdown log.

Usage: hours_log.py <author> < comments.json
Input: a JSON array of issue comments from the GitHub API. Only <author>'s comments count.
"""

import json
import re
import sys
from collections import defaultdict
from datetime import date, datetime, timedelta
from zoneinfo import ZoneInfo

ZONE = ZoneInfo("America/Los_Angeles")
FIRST_SPRINT = date(2026, 12, 10)
PREFIX = re.compile(r"\s*time spent\b", re.IGNORECASE)
ENTRY = re.compile(r"\s*time spent:\s*(\d+(?:\.\d+)?)\s*hours?\b", re.IGNORECASE)


def render(comments, author):
    sprints = defaultdict(list)
    unreadable = []
    for comment in sorted(comments, key=lambda c: (c["created_at"], c["id"])):
        if comment["user"]["login"] != author or not PREFIX.match(comment["body"]):
            continue
        issue = "#" + comment["issue_url"].rsplit("/", 1)[1]
        link = comment["html_url"]
        match = ENTRY.match(comment["body"])
        if not match:
            unreadable.append(f"- {issue}: [comment]({link})")
            continue
        created = datetime.fromisoformat(comment["created_at"].replace("Z", "+00:00"))
        day = created.astimezone(ZONE).date()
        sprint = (day - FIRST_SPRINT).days // 7 + 1
        sprints[sprint].append((day, issue, float(match.group(1)), link))

    lines = ["Updated automatically from the `Time spent` comments on each issue. "
             "Dates are when the time was logged."]
    for sprint in sorted(sprints, reverse=True):
        start = FIRST_SPRINT + timedelta(weeks=sprint - 1)
        end = start + timedelta(days=6)
        total = sum(entry[2] for entry in sprints[sprint])
        lines += ["", f"## Sprint {sprint} ({start} to {end}): {total:g} hours", "",
                  "| Logged | Issue | Hours |", "|---|---|---|"]
        lines += [f"| {day} | {issue} | [{hours:g}]({link}) |" for day, issue, hours, link in sprints[sprint]]
    if unreadable:
        lines += ["", "## Could not be read", "", *unreadable]
    return "\n".join(lines) + "\n"


if __name__ == "__main__":
    sys.stdout.write(render(json.load(sys.stdin), sys.argv[1]))
