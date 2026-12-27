"""One synthetic request. No API access."""
import socketserver
import relay


def mock(report):
    assert report == "SIMULATION · -42 dBFS"
    return "Mock received selected text"


if __name__ == "__main__":
    relay.analyze = mock
    with socketserver.TCPServer(("127.0.0.1", 0), relay.Relay) as server:
        server.code = b"0123456789abcdef"
        print(server.server_address[1], flush=True)
        server.timeout = 10
        server.handle_request()
