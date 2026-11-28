#!/bin/sh
set -eu

python -m edmotor.db migrate
python -m edmotor.pilot_seed
python -m edmotor.pilot_expansion
exec uvicorn edmotor.main:app --host 0.0.0.0 --port "${PORT:-8000}"
