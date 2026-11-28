#!/bin/bash
# Runs on the NCP Web/WAS VM through mormi-deploy-agent (see Mormi-INFRA/deploy).
# The agent has already pulled IMAGE_URI and written MORMI_ENV_FILE from the deploy bucket.
set -euo pipefail

: "${IMAGE_URI:?}" "${MORMI_ENV_FILE:?}"
CONTAINER=mormi-backend
NETWORK=mormi-services
CURL_IMAGE=curlimages/curl:8.10.1

if [ "${DEPLOY_ACTION:-deploy}" != deploy ]; then
  echo "unsupported action: ${DEPLOY_ACTION}"
  exit 1
fi

env_value() {
  awk -F= -v key="$1" '$1 == key {sub(/^[^=]*=/, ""); print; exit}' "${MORMI_ENV_FILE}"
}

# Check required settings before touching the running container.
for key in MORMI_DIALOGUE_BASE_URL MORMI_DIALOGUE_SERVICE_KEY MORMI_OBSERVATION_INGEST_KEY; do
  if [ -z "$(env_value "${key}")" ]; then
    echo "${key} is not set in the env file"
    exit 1
  fi
done

docker network create "${NETWORK}" >/dev/null 2>&1 || true
previous_image="$(docker inspect --format '{{.Config.Image}}' "${CONTAINER}" 2>/dev/null || true)"

start_container() {
  docker rm -f "${CONTAINER}" >/dev/null 2>&1 || true
  # Only Nginx publishes a host port; BE is reachable inside the Docker network.
  docker run -d \
    --name "${CONTAINER}" \
    --restart unless-stopped \
    --network "${NETWORK}" \
    --env-file "${MORMI_ENV_FILE}" \
    --log-opt max-size=10m \
    --log-opt max-file=5 \
    "$1" >/dev/null
}

wait_healthy() {
  for _ in $(seq 1 45); do
    if docker run --rm --network "container:${CONTAINER}" "${CURL_IMAGE}" \
      -fsS -o /dev/null --max-time 3 http://localhost:8080/health 2>/dev/null; then
      return 0
    fi
    # --restart keeps a crashing container listed, so treat repeated restarts as failure.
    if ! docker ps --format '{{.Names}}' | grep -qx "${CONTAINER}" \
      || [ "$(docker inspect --format '{{.RestartCount}}' "${CONTAINER}" 2>/dev/null || echo 0)" -ge 2 ]; then
      return 1
    fi
    sleep 2
  done
  return 1
}

echo "starting ${IMAGE_URI}"
start_container "${IMAGE_URI}"
if ! wait_healthy; then
  echo "new container did not become healthy"
  docker logs --tail=80 "${CONTAINER}" 2>&1 || true
  if [ -n "${previous_image}" ] && [ "${previous_image}" != "${IMAGE_URI}" ]; then
    echo "rolling back to ${previous_image}"
    start_container "${previous_image}"
    wait_healthy && echo "rollback healthy" || echo "rollback also unhealthy"
  fi
  exit 1
fi
echo "backend is healthy"

# Check AI from the BE container's network position, first open health, then the shared service key.
# A failure here keeps the new BE running because rolling it back would not fix AI.
dialogue_url="$(env_value MORMI_DIALOGUE_BASE_URL)"
if ! docker run --rm --network "container:${CONTAINER}" "${CURL_IMAGE}" \
  --connect-timeout 3 --max-time 12 -fsS -o /dev/null "${dialogue_url%/}/health"; then
  echo "Mormi-AI is unreachable from the backend container"
  exit 1
fi
# Pass the key through the environment so it does not appear in the host process list.
MORMI_DIALOGUE_SERVICE_KEY="$(env_value MORMI_DIALOGUE_SERVICE_KEY)" \
  docker run --rm --network "container:${CONTAINER}" -e MORMI_DIALOGUE_SERVICE_KEY \
  --entrypoint sh "${CURL_IMAGE}" -c \
  'curl --connect-timeout 3 --max-time 12 -fsS -o /dev/null -H "X-Mormi-Service-Key: ${MORMI_DIALOGUE_SERVICE_KEY}" "$0/health/authenticated"' \
  "${dialogue_url%/}" || {
  echo "Mormi-AI service key does not match the backend configuration"
  exit 1
}
echo "Mormi-AI reachable with the service key"

# The new container is healthy, so earlier images are no longer needed for rollback.
docker image prune -af >/dev/null 2>&1 || true
df -h / | tail -1
