import unittest
from archive_status import status


def progress(**updates):
    fields = dict(decoded=100, unchanged=50, committed=50, sourceErrors=0,
                  discovered='true', pending=4, waitingActive=4,
                  protectedConflicts=0, sourceChanges=0)
    fields.update(updates)
    return '[12:00:00] V4 archive minecraft:overworld: ArchiveProgress[' + ', '.join(f'{k}={v}' for k,v in fields.items()) + ']'


class ArchiveStatusTest(unittest.TestCase):
    def test_idle(self):
        self.assertTrue(status([progress()]*3)['archive_idle'])

    def test_insufficient(self):
        self.assertFalse(status([progress()]*2)['archive_idle'])

    def test_discovery_incomplete(self):
        self.assertFalse(status([progress(discovered='false')]*3)['archive_idle'])

    def test_pending(self):
        self.assertFalse(status([progress(pending=5)]*3)['archive_idle'])

    def test_proto_wait_is_quiet_not_complete(self):
        result = status([progress(pending=6, waitingProto=2, deferred=10)]*3)
        self.assertFalse(result['archive_idle'])
        self.assertTrue(result['archive_quiet'])

    def test_runnable_and_retry_not_quiet(self):
        self.assertFalse(status([progress(pending=7, waitingProto=2)]*3)['archive_quiet'])
        self.assertFalse(status([progress(pending=6, waitingProto=2, deferred=i) for i in range(3)])['archive_quiet'])

    def test_source_failures(self):
        self.assertFalse(status([progress(sourceErrors=1)]*3)['archive_idle'])
        self.assertFalse(status([progress(protectedConflicts=1)]*3)['archive_idle'])

    def test_changing(self):
        self.assertFalse(status([progress(committed=i) for i in range(3)])['archive_idle'])

    def test_malformed(self):
        self.assertFalse(status([progress()]*3 + ['V4 archive minecraft:overworld: ArchiveProgress[decoded=1]'])['archive_idle'])

    def test_dimension(self):
        self.assertFalse(status([progress()]*3, 'minecraft:the_nether')['archive_idle'])


if __name__ == '__main__':
    unittest.main()
