FROM python:3.12.12-slim-bookworm@sha256:593bd06efe90efa80dc4eee3948be7c0fde4134606dd40d8dd8dbcade98e669c
WORKDIR /work
COPY data-plane/ data-plane/
COPY tests/requirements.txt tests/requirements.txt
RUN python -m pip install --no-cache-dir -r tests/requirements.txt
COPY tests/conftest.py tests/conftest.py
COPY tests/integration/ tests/integration/
COPY tests/e2e/ tests/e2e/
COPY docs/05-构件设计/database/es/mappings/asp_outputs.template.json docs/05-构件设计/database/es/mappings/asp_outputs.template.json
COPY docs/05-构件设计/database/es/mappings/asp_scholars.template.json docs/05-构件设计/database/es/mappings/asp_scholars.template.json
ENV PYTHONUNBUFFERED=1 PYTHONDONTWRITEBYTECODE=1 PYTHONPATH=/work/tests
