#!/usr/bin/env bash
# 21f77 — crash-report receiver (Cloudflare Worker) host tests with an in-memory KV double.
set -euo pipefail
cd "$(dirname "$0")/../infrastructure/crash-worker"
node --test worker.test.mjs
