cmake_minimum_required(VERSION 3.22.1)
project(mousegrab C)

add_executable(mousegrab mousegrab.c)
set_target_properties(mousegrab PROPERTIES
    OUTPUT_NAME "libmousegrab.so"
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_LIBRARY_OUTPUT_DIRECTORY}")
