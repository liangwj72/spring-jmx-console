#!/bin/sh
# 组件只构建一次，再用每个支持的 Spring Boot 版本运行同样的测试。
# 参数会传给 Maven，例如只改后端时：./test-all.sh -Dskip.frontend=true
set -e
cd "$(dirname "$0")"

mvn -q -f java-backend clean install "$@"
for version in 3.0.13 3.5.16 4.0.11 4.2.1; do
    echo "==== Spring Boot $version"
    for module in java-backend-test java-backend-test-plain; do
        mvn -q -f $module clean verify -Dspring-boot.version=$version
    done
done
echo "全部通过"
