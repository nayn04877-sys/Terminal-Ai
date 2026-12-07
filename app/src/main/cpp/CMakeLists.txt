cmake_minimum_required(VERSION 3.22.1)
project(forgelab_pty LANGUAGES CXX)

add_library(
    forgelab_pty
    SHARED
    forgelab_pty.cpp
)

find_library(log-lib log)

target_link_libraries(
    forgelab_pty
    ${log-lib}
)
