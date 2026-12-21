/// 接口与网络错误。页面层只消费 [message]（面向用户的中文提示）。
class ApiException implements Exception {
  const ApiException(this.message, {this.code = -1, this.statusCode});

  final String message;
  final int code;
  final int? statusCode;

  bool get isNetworkError => statusCode == null && code == -1;
  bool get isUnauthorized => statusCode == 401 || code == 40100;
  bool get isQuotaExceeded => code == 41001 || statusCode == 429;

  @override
  String toString() => message;
}

/// 需要登录（或登录态失效）才能执行的业务操作。
class AuthRequiredException extends ApiException {
  const AuthRequiredException([super.message = '登录后可收藏与同步']) : super(code: 40100, statusCode: 401);
}

/// 把任意异常转成可展示文案。
String friendlyErrorMessage(Object error) {
  if (error is ApiException) return error.message;
  return '操作失败，请稍后重试';
}
