.PHONY: help build up down logs ps restart clean

COMPOSE ?= docker compose

help:
	@echo "VastCortex Docker targets:"
	@echo "  make build    Build the application image"
	@echo "  make up       Build and start postgres + vast-cortex"
	@echo "  make down     Stop and remove containers"
	@echo "  make logs     Follow compose logs"
	@echo "  make ps       Show compose service status"
	@echo "  make restart  Restart compose services"
	@echo "  make clean    Stop the stack and delete named volumes"

build:
	$(COMPOSE) build

up:
	$(COMPOSE) up -d --build

down:
	$(COMPOSE) down

logs:
	$(COMPOSE) logs -f

ps:
	$(COMPOSE) ps

restart:
	$(COMPOSE) restart

clean:
	$(COMPOSE) down -v --remove-orphans
