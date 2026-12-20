# Foreign Dependencies

Foreign package dependencies (Python packages required by FFI-based libraries) are not installed automatically. The `python` runtime must be installed and available on `PATH`, and its packages must be set up manually.

## Python

If a `.venv/` directory exists in the project root, `jo run` uses `.venv/bin/python` automatically. Otherwise, it falls back to the system `python`.

Create a virtual environment and install the required packages:

```sh
python -m venv .venv
.venv/bin/pip install <package1> <package2> ...
```
