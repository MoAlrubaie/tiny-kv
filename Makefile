# One-command entry points. `make demo` works from a fresh clone with only Java 21+ installed.

JAVA ?= $(if $(JAVA_HOME),$(JAVA_HOME)/bin/java,java)
MVNW := ./mvnw -q -B
DEMO_ARGS ?=

.PHONY: help demo test lint format clean

help: ## Show this help
	@grep -E '^[a-z-]+:.*## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*## "}; {printf "  make %-8s %s\n", $$1, $$2}'

demo: ## Run the same requests through every W and R, and print what each one costs
	@$(MVNW) compile
	@$(JAVA) -cp target/classes io.github.moalrubaie.tinykv.demo.Demo $(DEMO_ARGS)

test: ## Unit tests, and the main claim over many seeds
	./mvnw -B test

lint: ## Check formatting
	$(MVNW) spotless:check

format: ## Auto-format the code
	$(MVNW) spotless:apply

clean: ## Remove build output
	$(MVNW) clean
