cmake_minimum_required(VERSION 3.22.1)
project("a10_core" LANGUAGES CXX)

add_library(
    a10_core
    SHARED
    a10_native_core.cpp
)

find_library(log-lib log)

target_link_libraries(
    a10_core
    ${log-lib}
)
