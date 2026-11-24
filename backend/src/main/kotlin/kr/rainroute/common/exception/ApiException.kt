package kr.rainroute.common.exception

class ApiException(val status: Int, val code: String, message: String) : RuntimeException(message)
