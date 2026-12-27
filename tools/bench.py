"""Read-only bench smoke test for a flashed and otherwise disconnected board."""
import sys
import time
import serial


def check(port):
    with serial.Serial(port, 115200, timeout=4) as board:
        time.sleep(2)
        board.reset_input_buffer()

        def exchange(request, prefix):
            board.write(request + b"\n")
            line = board.readline().decode("ascii", "replace").strip()
            if not line.startswith(prefix):
                raise RuntimeError(f"{request!r} returned {line!r}")
            print(line)
            return line

        hello = exchange(b"HELLO", "OK EMBER/1 ")
        if "ADC" not in hello.split() or "BURST" not in hello.split():
            raise RuntimeError("Incompatible build")
        exchange(b"x" * 129, "ERR FRAME")
        exchange(b"PWM 256", "ERR COMMAND_OR_RANGE")
        exchange(b"RF 1", "ERR COMMAND_OR_RANGE")
        reading = exchange(b"ADC", "OK ADC ")
        if not 0 <= int(reading.split()[2]) <= 3600:
            raise RuntimeError("ADC reading outside expected span")
        exchange(b"HELLO", "OK EMBER/1 ")


if __name__ == "__main__":
    check(sys.argv[1])
