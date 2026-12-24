cmake_minimum_required(VERSION 3.22.1)
project("droidshift_vm")

add_library(droidshift_vm SHARED
    vm_bridge.cpp
    vmm_bridge.cpp
)

find_library(log-lib log)
find_library(android-lib android)

target_link_libraries(droidshift_vm
    ${log-lib}
    ${android-lib}
)
