"""Conservative archive-idle gate for a single private QA client log.

Not a whole-world coverage certificate: pending active chunks may remain.
Require consecutive unchanged archive progress samples and completed discovery.
"""
import argparse
import json
import re

LINE = re.compile(r'V4 archive ([^: ]+:[^: ]+): ArchiveProgress\[')
FIELDS = re.compile(r'\b(decoded|unchanged|committed|sourceErrors|pending|waitingActive|waitingProto|deferred|protectedConflicts|sourceChanges|discovered)=(\d+|true|false)(?=,|\])')
REQUIRED = set('decoded unchanged committed sourceErrors pending waitingActive protectedConflicts sourceChanges discovered'.split())


def status(lines, dimension='minecraft:overworld', windows=3):
    if windows < 2:
        raise ValueError('require at least two windows')
    records = []
    for line in lines:
        m = LINE.search(line)
        if not m or m.group(1) != dimension:
            continue
        fields = dict(FIELDS.findall(line[m.end():]))
        if not REQUIRED <= fields.keys():
            # Never infer idle from a missing or truncated progress record.
            records.clear()
            continue
        r = {k: (v == 'true' if k == 'discovered' else int(v)) for k, v in fields.items()}
        records.append(r)
        records = records[-windows:]
    latest = records[-1] if records else None
    reasons = []
    if len(records) < windows:
        reasons.append('insufficient progress samples')
    if latest is not None:
        if any(not r['discovered'] for r in records):
            reasons.append('archive discovery incomplete')
        if any(r['pending'] != r['waitingActive'] for r in records):
            reasons.append('inactive pending work or inconsistent counts')
        if any(r['sourceErrors'] or r['protectedConflicts'] for r in records):
            reasons.append('source errors or protected conflicts')
        if any(r != latest for r in records):
            reasons.append('archive counters still changing')
    # Quiet is not completion. A proto wait retains its durable token and
    # may become runnable later. Keep the original strict idle gate separate.
    quiet_reasons = [r for r in reasons if r != 'inactive pending work or inconsistent counts']
    if any(r['pending'] != r['waitingActive'] + r.get('waitingProto', 0) for r in records):
        quiet_reasons.append('runnable pending work or inconsistent counts')
    return {'dimension': dimension, 'samples': len(records),
            'required_samples': windows, 'archive_idle': not reasons,
            'reasons': reasons, 'archive_quiet': not quiet_reasons,
            'quiet_reasons': quiet_reasons, 'latest': latest}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('log')
    parser.add_argument('--dimension', default='minecraft:overworld')
    parser.add_argument('--windows', type=int, default=3)
    args = parser.parse_args()
    with open(args.log, encoding='utf-8', errors='replace') as stream:
        result = status(stream, args.dimension, args.windows)
    print(json.dumps(result, indent=2))
    return 0 if result['archive_idle'] else 1


if __name__ == '__main__':
    raise SystemExit(main())
