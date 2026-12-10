import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(__file__)))
from storage import ConversationStore


class ConversationStoreTests(unittest.TestCase):
    def test_messages_round_trip_in_order(self):
        with tempfile.TemporaryDirectory() as folder:
            store = ConversationStore(folder)
            store.initialize()
            store.add_message("test-conversation", "user", "Namaste")
            store.add_message("test-conversation", "assistant", "Namaste! Main JAADU hoon.")
            messages = store.get_messages("test-conversation")
            self.assertEqual([item["role"] for item in messages], ["user", "assistant"])
            self.assertEqual(messages[0]["content"], "Namaste")
            self.assertEqual(messages[1]["content"], "Namaste! Main JAADU hoon.")

    def test_conversations_are_isolated(self):
        with tempfile.TemporaryDirectory() as folder:
            store = ConversationStore(folder)
            store.initialize()
            store.add_message("one", "user", "A")
            self.assertEqual(store.get_messages("two"), [])


if __name__ == "__main__":
    unittest.main()
